package ic2.port.crops;

import dev.architectury.registry.menu.ExtendedMenuDataProvider;
import ic2.api.energy.EnergyNode;
import ic2.port.EnergyNetwork;
import ic2.port.MachineContainers;
import ic2.port.energy.StorageSlots;
import ic2.port.logic.FluidContainers;
import ic2.port.logic.MachineCanner;
import ic2.port.transport.Upgrades;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Items;
import ic2.api.transport.FluidPort;
import ic2.port.transport.NativeTank;
import ic2.port.IndustrialInventory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.MOISTURE;

/** Both machines visit one position every ten ticks, in a 9 × 3 × 9 box. */
final class FarmMachineEntity extends IndustrialInventory implements EnergyNode, FluidPort, NativeTank.Owner, ExtendedMenuDataProvider<Boolean> {
    private final NativeTank waterPort, herbicidePort;
    @Override public NativeTank nativeTank() { return waterPort; }
    @Override public NativeTank secondaryTank() { return herbicidePort; }

    private final FarmLayout layout;
    private final boolean matron;
    private int energy, position, water, herbicide;

    FarmMachineEntity(BlockPos pos, BlockState state) {
        super(CropContent.machineType.get(), pos, state, state.getBlock() == CropContent.matron.get() ? 2 : 3);
        matron = state.getBlock() == CropContent.matron.get();
        layout = matron ? FarmLayout.MATRON : FarmLayout.HARVESTER;
        waterPort = matron ? new NativeTank(this,new NativeTank.Contents(FarmLayout.TANK,
                () -> "minecraft:water",() -> water,(id,amount) -> water=amount),
                side -> side != null,side -> false,"minecraft:water"::equals) : null;
        herbicidePort = matron ? new NativeTank(this,new NativeTank.Contents(FarmLayout.TANK,
                () -> "ic2:weed_ex",() -> herbicide,(id,amount) -> herbicide=amount),
                side -> side != null,side -> false,"ic2:weed_ex"::equals) : null;
    }
    @Override public Boolean getExtraData(ServerPlayer player) { return matron; }
    @Override public StreamCodec<? super RegistryFriendlyByteBuf, Boolean> getExtraDataCodec() {
        return ByteBufCodecs.BOOL;
    }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory player) {
        return new FarmMenu(id, player, matron, this);
    }
    int reading(int index) {
        return switch (index) { case 0 -> energy; case 1 -> water; case 2 -> herbicide; default -> 0; };
    }
    @Override public int sinkTier() { return FarmLayout.TIER; }
    @Override public int demandedEu() { return FarmLayout.CAPACITY - energy; }
    @Override public void insertEu(int amount) {
        energy += Math.clamp(amount, 0, demandedEu());
        setChanged();
    }
    @Override public boolean hasFluidPort() { return matron; }
    @Override public long fill(String id, long amount, boolean simulate) {
        if (isRemoved() || nativeTransferPending()) return 0;
        if (!matron || amount <= 0) return 0;
        boolean hydration = id.equals("minecraft:water");
        if (!hydration && !id.equals("ic2:weed_ex")) return 0;
        int received = (int) Math.min(amount, FarmLayout.TANK - (hydration ? water : herbicide));
        if (!simulate && received > 0) {
            if (hydration) water += received;
            else herbicide += received;
            setChanged();
        }
        return received;
    }
    @Override public long drain(String id, long amount, boolean simulate) { return 0; }
    @Override public String fluidId() { return ""; }
    @Override public int getMaxStackSize() { return 64; }

    static String contents(ItemStack stack) {
        if (stack.getItem() instanceof CropCell)
            return CropCell.amount(stack) > 0 ? CropCell.fluid(stack) : "";
        String id = key(stack);
        var portable = MachineCanner.PORTABLES.get(id);
        if (portable == null) return FluidContainers.CELLS.getOrDefault(id, "");
        int amount = MachineContainers.portableAmount(id, stack);
        return stack.getCount() == 1 && MachineCanner.acceptsPortable(MachineCanner.EMPTY, id, amount)
                ? portable.fluid() : "";
    }
    static boolean accepts(FarmLayout layout, int slot, ItemStack stack, int water, int herbicide) {
        if (stack.isEmpty() || slot < 0 || slot >= layout.cells.size()) return false;
        if (slot > layout.battery) return layout.upgrade(key(stack));
        if (slot == layout.battery) return (layout == FarmLayout.MATRON || !stack.is(Items.REDSTONE))
                && StorageSlots.accepts(1, stack, FarmLayout.TIER);
        if (layout == FarmLayout.HARVESTER) return true;
        return switch (slot) {
            case 0, 1, 2, 3, 4, 5, 6 -> key(stack).equals("ic2:fertilizer");
            // InvSlotConsumableLiquidByTank filters by the current contents, not by the
            // tank's fill predicate. When empty it accepts all non-empty fluid containers.
            case 7 -> water == 0 ? !contents(stack).isEmpty() : contents(stack).equals("minecraft:water");
            case 8 -> herbicide == 0 ? !contents(stack).isEmpty() : contents(stack).equals("ic2:weed_ex");
            default -> false;
        };
    }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        return accepts(layout, slot, stack, water, herbicide);
    }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction face) {
        return layout.automaticInput(slot) && canPlaceItem(slot, stack);
    }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction face) {
        return layout.automaticOutput(slot);
    }
    private void transfer(int slot, String id) {
        var cell = getItem(slot);
        if (cell.isEmpty() || !id.equals(contents(cell))) return;
        boolean bucket = key(cell).endsWith("_bucket");
        int amount = bucket ? 1000 : CropCell.amount(cell);
        int used = (int) fill(id, amount, true);
        if (used == 0) return;
        // EmptyFullToOutput leaves a partially drained single universal cell in the input.
        if (used < amount) {
            if (bucket || cell.getCount() != 1) return;
            setItem(slot, CropCell.withAmount(cell, amount - used));
            fill(id, used, false);
            return;
        }
        var empty = bucket ? cell.transmuteCopy(Items.BUCKET, 1) : CropCell.withAmount(cell, 0);
        if (!fits(slot + 2, empty)) return;
        cell.shrink(1);
        add(slot + 2, empty);
        fill(id, used, false);
    }
    private void organizeFertilizer() {
        for (int i = 1; i < 7; i++) {
            var source = getItem(i);
            for (int j = 0; j < i && !source.isEmpty(); j++) {
                var dest = getItem(j);
                if (!dest.isEmpty() && !ItemStack.isSameItemSameComponents(source, dest)) continue;
                int amount = Math.min(source.getCount(), Math.min(64, source.getMaxStackSize()) - dest.getCount());
                if (amount > 0) add(j, source.split(amount));
            }
        }
    }
    private void tend(BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof CropEntity crop) {
            for (int i = 0; i < 7; i++) {
                if (!key(getItem(i)).equals("ic2:fertilizer")) continue;
                if (crop.plot.fertilize(false)) {
                    getItem(i).shrink(1);
                    energy -= 10;
                }
                break;
            }
            int used = crop.plot.hydrate(water);
            if (used > 0) { water -= used; energy -= 10; }
            used = crop.plot.weedEx(herbicide, false);
            if (used > 0) { herbicide -= used; energy -= 10; }
            crop.setChanged();
        } else if (water > 0 && level.getBlockState(pos).getBlock() == Blocks.FARMLAND) {
            var state = level.getBlockState(pos);
            int moisture = state.getValue(MOISTURE);
            int used = Math.min(water, 7 - moisture);
            if (used > 0) {
                water -= used;
                energy -= 10;
                level.setBlockAndUpdate(pos, state.setValue(MOISTURE, moisture + used));
            }
        }
    }
    private void harvest(BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof CropEntity entity)) return;
        Crop card = entity.plot.crop();
        if (card == null || entity.plot.size() != card.optimal() && entity.plot.size() != card.maxSize) return;
        boolean full = true;
        for (int i = 0; i < 15; i++) {
            ItemStack stack = getItem(i);
            if (stack.isEmpty() || stack.getCount() < Math.min(64, stack.getMaxStackSize())) {
                full = false;
                break;
            }
        }
        if (full) return;
        for (ItemStack drop : entity.harvest()) {
            for (int i = 0; i < 15 && !drop.isEmpty(); i++) {
                var present = getItem(i);
                if (!present.isEmpty() && !ItemStack.isSameItemSameComponents(present, drop)) continue;
                int room = Math.min(64, drop.getMaxStackSize()) - present.getCount();
                if (room > 0) add(i, drop.split(room));
            }
            if (!drop.isEmpty()) Block.popResource(level, worldPosition, drop);
            if (energy >= 20) energy -= 20;
        }
    }
    void tick() {
        if (nativeTransferPending()) return;
        var battery = getItem(layout.battery);
        if (canPlaceItem(layout.battery, battery)) {
            int supplied = StorageSlots.discharge(battery, sinkTier(), demandedEu());
            if (supplied > 0) insertEu(supplied);
        }
        for (int slot = layout.battery + 1; slot < layout.cells.size(); slot++) {
            var module = getItem(slot);
            if (!canPlaceItem(slot, module)) continue;
            if (key(module).equals("ic2:fluid_pulling_upgrade"))
                MachineContainers.fluidUpgrade(level, worldPosition, this, module);
            else Upgrades.operate(level, worldPosition, this, slot);
        }
        if (matron) {
            transfer(7, "minecraft:water");
            transfer(8, "ic2:weed_ex");
            organizeFertilizer();
        }
        if (level.getGameTime() % 10 == 0 && energy >= (matron ? 31 : 21)) scan();
        EnergyNetwork.enqueue(level, worldPosition, this);
    }
    private void scan() {
        position = (position + 1) % 243;
        var pos = worldPosition.offset(position % 9 - 4, position / 81 - 1, position / 9 % 9 - 4);
        energy--;
        if (level.isLoaded(pos)) {
            if (matron) tend(pos); else harvest(pos);
        }
        setChanged();
    }
    Component status() {
        var message = Component.literal(energy + " / 10000 EU");
        if (matron) message.append(" · ").append(Component.translatable("crop.ic2.tanks", water, herbicide));
        return message;
    }
    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("eu", energy);
        out.putInt("position", position);
        out.putInt("water", water);
        out.putInt("weedEx", herbicide);
    }
    @Override protected void loadAdditional(ValueInput in) {
        if (nativeTransferPending()) return;
        super.loadAdditional(in);
        energy = Math.clamp(in.getIntOr("eu", 0), 0, FarmLayout.CAPACITY);
        position = Math.clamp(in.getIntOr("position", 0), 0, 242);
        water = Math.clamp(in.getIntOr("water", 0), 0, FarmLayout.TANK);
        herbicide = Math.clamp(in.getIntOr("weedEx", 0), 0, FarmLayout.TANK);
    }
}
