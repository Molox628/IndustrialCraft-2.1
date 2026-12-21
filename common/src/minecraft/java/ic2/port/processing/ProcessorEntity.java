package ic2.port.processing;

import dev.architectury.registry.menu.ExtendedMenuDataProvider;
import ic2.api.energy.EnergyNode;
import ic2.port.audio.AudioContent;
import ic2.api.transport.FluidPort;
import ic2.port.transport.NativeTank;
import ic2.port.EnergyNetwork;
import ic2.port.IndustrialInventory;
import ic2.port.MachineContainers;
import ic2.port.MachineMenu;
import ic2.port.energy.EnergizedItem;
import ic2.port.transport.TankItem;
import ic2.port.logic.MachineCanner;
import ic2.port.transport.FluidSlots;
import ic2.port.logic.MachineProcessor;
import ic2.port.materials.MaterialContent;
import ic2.port.transport.Upgrades;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** The original nine saved slots remain fixed. The display order follows IC2 2.8.222. */
public final class ProcessorEntity extends IndustrialInventory implements EnergyNode, FluidPort, NativeTank.Owner, MachineContainers,
        ExtendedMenuDataProvider<String> {
    private final NativeTank tankPort;
    @Override public NativeTank nativeTank() { return tankPort; }

    private final MachineProcessor machine;
    private int soundState;

    @Override public boolean triggerEvent(int id, int data) {
        return AudioContent.receive(level, worldPosition, getBlockState(), id, data) || super.triggerEvent(id, data);
    }

    ProcessorEntity(BlockPos pos, BlockState state) {
        super(ProcessingContent.type.get(),pos,state,1);
        machine = new MachineProcessor(((ProcessingContent.ProcessingBlock)state.getBlock()).name);
        tankPort = machine.tank() == null ? null : new NativeTank(this,machine.tank(),
                side -> side != null,side -> side != null,ProcessorEntity::allowed);
    }

    private static boolean allowed(String fluid) {
        return MachineCanner.valid(fluid) && TankItem.code(fluid)>0;
    }

    private static String ingredient(String name, int slot, ItemStack stack) {
        if (stack.isEmpty() || stack.getCount() > stack.getMaxStackSize()) return "";
        String item = key(stack);
        if (slot >= 5) return item;
        if ((slot == 0 || slot == 2) && name.equals(MachineProcessor.BOTTLER)
                && stack.getCount() == 1 && MachineCanner.PORTABLES.containsKey(item)) return item;
        if (!stack.getComponentsPatch().isEmpty()) return "";
        if (name.equals(MachineProcessor.INDUCTION) && (slot == 0 || slot == 2))
            return MaterialContent.recipeKey(stack,item);
        return item;
    }

    @Override public String item(int slot) { return ingredient(machine.name(),slot,getItem(slot)); }

    public static boolean accepts(String name, int tier, String fluid, int slot, ItemStack stack, Container inventory) {
        if (slot == 4) return EnergizedItem.accepts(stack,tier,true);
        if (name.equals(MachineProcessor.BOTTLER) && (slot==0 || slot==2))
            return FluidSlots.accepts(stack,slot==2,fluid);
        String id = ingredient(name,slot,stack);
        if (id.isEmpty()) return false;
        String partner = "";
        if (name.equals(MachineProcessor.SOLID) && (slot == 0 || slot == 2))
            partner = ingredient(name,2-slot,inventory.getItem(2-slot));
        int level = MachineCanner.PORTABLES.containsKey(id) ? MachineContainers.portableAmount(id,stack) : 0;
        return MachineProcessor.accepts(name,slot,id,partner,fluid,level);
    }

    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        return accepts(machine.name(),machine.tier(),fluidId(),slot,stack,this);
    }

    @Override public int[] getSlotsForFace(Direction face) {
        return machine.induction() ? new int[]{0, 2, 1, 3} : new int[]{0, 2, 1};
    }

    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction face) {
        if (slot != 0 && slot != 2 || !canPlaceItem(slot, stack)) return false;
        // A partially filled portable tank can qualify for both operations. Prefer
        // draining above the bottler and filling below it, as in the original InvSlots.
        if (machine.tank() != null) {
            if (slot == 0 && face == Direction.DOWN && canPlaceItem(2, stack)) return false;
            if (slot == 2 && face == Direction.UP && canPlaceItem(0, stack)) return false;
        }
        return true;
    }

    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction face) {
        return slot == 1 || machine.induction() && slot == 3;
    }

    @Override public int sinkTier() { return machine.tier(); }
    @Override public int demandedEu() { return machine.capacity()-machine.energy(); }
    @Override public void insertEu(int amount) {
        machine.insertEu(amount);
        setChanged();
    }

    @Override public String fluidId() { return machine.tank() == null ? "" : machine.tank().fluidId(); }
    @Override public boolean hasFluidPort() { return machine.tank() != null; }
    @Override public long fill(String id, long amount, boolean simulate) {
        if (isRemoved() || nativeTransferPending()) return 0;
        if (machine.tank() == null || !allowed(id)) return 0;
        long moved = machine.tank().fill(id,amount,simulate);
        if (!simulate && moved > 0) setChanged();
        return moved;
    }
    @Override public long drain(String id, long amount, boolean simulate) {
        if (isRemoved() || nativeTransferPending()) return 0;
        if (machine.tank() == null) return 0;
        long moved = machine.tank().drain(id,amount,simulate);
        if (!simulate && moved > 0) setChanged();
        return moved;
    }

    static void tick(Level level, BlockPos pos, BlockState state, ProcessorEntity entity) {
        if (entity.nativeTransferPending()) return;
        var machine = entity.machine;
        int heat = machine.heat(), progress = machine.progress(), eu = machine.energy();
        machine.configure(entity);
        EnergyNetwork.enqueue(level,pos,entity);
        int moved = EnergizedItem.transfer(entity.getItem(4),machine.tier(),entity.demandedEu(),true);
        if (moved > 0) entity.insertEu(moved);
        boolean powered = machine.induction() && EnergyNetwork.signal(level,pos,entity,5,7);
        boolean wasActive = state.getValue(BlockStateProperties.LIT);
        int before = machine.energy();
        boolean active = machine.tick(entity,powered,wasActive);
        if (machine.induction()) entity.soundState = AudioContent.induction(level, pos, state,
                entity.soundState, active, before - machine.energy());
        for (int i=5; i < (machine.induction() ? 7 : 9); i++) {
            Upgrades.operate(level,pos,entity,i);
            if (machine.tank() != null) MachineContainers.fluidUpgrade(level,pos,entity,entity.getItem(i));
        }
        if (heat != machine.heat() || progress != machine.progress() || eu != machine.energy()) entity.setChanged();
        if (wasActive != active)
            level.setBlock(pos,state.setValue(BlockStateProperties.LIT,active),Block.UPDATE_CLIENTS);
    }

    int comparator() { return machine.comparator(); }

    @Override public String getExtraData(ServerPlayer player) { return machine.name(); }

    @Override public StreamCodec<? super RegistryFriendlyByteBuf,String> getExtraDataCodec() {
        return ByteBufCodecs.STRING_UTF8;
    }

    @Override protected AbstractContainerMenu createMenu(int id, Inventory player) {
        return new MachineMenu(id,player,machine.name(),this,new ContainerData() {
            @Override public int get(int index) {
                int value = switch (index/2) {
                    case 0 -> machine.energy();
                    case 1 -> machine.capacity();
                    case 2 -> machine.progress();
                    case 3 -> machine.duration();
                    case 6 -> machine.heat();
                    case 8 -> machine.tier();
                    case MachineMenu.INPUT_ID -> TankItem.code(fluidId());
                    case MachineMenu.INPUT_VOLUME -> machine.tank() == null ? 0 : machine.tank().amount();
                    default -> 0;
                };
                return value >>> ((index%2)*16) & 65535;
            }
            @Override public void set(int index, int value) {}
            @Override public int getCount() { return MachineMenu.FIELDS*2; }
        });
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("eu",machine.energy());
        out.putInt("heat",machine.heat());
        out.putInt("progress",machine.progress());
        out.putInt("tank",machine.tank() == null ? 0 : machine.tank().amount());
        out.putString("fluid",fluidId());
    }

    @Override protected void loadAdditional(ValueInput in) {
        if (nativeTransferPending()) return;
        super.loadAdditional(in);
        machine.configure(this);
        machine.restore(in.getIntOr("eu",0),in.getIntOr("heat",0),in.getIntOr("progress",0),
                in.getStringOr("fluid",""),in.getIntOr("tank",0));
    }
}
