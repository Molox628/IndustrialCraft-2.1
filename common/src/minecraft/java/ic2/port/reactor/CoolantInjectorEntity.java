package ic2.port.reactor;

import dev.architectury.registry.menu.ExtendedMenuDataProvider;
import ic2.api.energy.EnergyNode;
import ic2.api.energy.Side;
import ic2.port.EnergyNetwork;
import ic2.port.energy.StorageSlots;
import ic2.port.transport.Upgrades;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import static ic2.port.reactor.CoolantInjector.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;

public final class CoolantInjectorEntity extends ReactorInventory implements EnergyNode, ExtendedMenuDataProvider<Boolean> {
    private static final int[] EXPOSED = IntStream.range(0, INPUTS).toArray();
    private final boolean rsh;
    private int eu;

    CoolantInjectorEntity(BlockPos pos, BlockState state) {
        super(ReactorContent.injectorType.get(), pos, state, SIZE, null);
        rsh = state.getBlock() == ReactorContent.rsh.get();
    }

    @Override public Boolean getExtraData(ServerPlayer player) { return rsh; }
    @Override public StreamCodec<? super RegistryFriendlyByteBuf, Boolean> getExtraDataCodec() {
        return ByteBufCodecs.BOOL;
    }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory player) {
        return new InjectorMenu(id, player, rsh, this);
    }

    @Override public int sinkTier() { return 2; }
    @Override public int demandedEu() { return CAPACITY - eu; }
    @Override public boolean acceptsFrom(Side side) {
        var pos = worldPosition.offset(side.dx, side.dy, side.dz);
        if (level == null || !level.hasChunkAt(pos)) return false;
        var state = level.getBlockState(pos);
        return !state.is(ReactorContent.core.get()) && !state.is(ReactorContent.chamber.get());
    }
    @Override public void insertEu(int amount) {
        if (amount < 0 || amount > demandedEu()) throw new IllegalArgumentException("Invalid injector charge");
        eu += amount;
        setChanged();
    }

    static boolean accepts(boolean rsh, int slot, ItemStack stack) {
        if (slot < 0 || slot >= SIZE || stack.isEmpty()) return false;
        if (slot < INPUTS) return stack.is(rsh ? Items.REDSTONE_BLOCK : Items.LAPIS_BLOCK)
                && Upgrades.sortingMatch(stack, stack.getItem().getDefaultInstance());
        if (slot < DISCHARGE) return Upgrades.isItemPuller(stack);
        return StorageSlots.accepts(1, stack, 2);
    }

    @Override public boolean canPlaceItem(int slot, ItemStack stack) { return accepts(rsh, slot, stack); }
    @Override public int[] getSlotsForFace(Direction face) { return EXPOSED.clone(); }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction face) {
        return slot < INPUTS && canPlaceItem(slot, stack);
    }

    int comparator() {
        // TileEntityInventory ignores upgrades but includes the electrical discharge slot.
        int used = 0;
        for (int i = 0; i < SIZE; i++) {
            if (i >= INPUTS && i != DISCHARGE) continue;
            var stack = getItem(i);
            if (!stack.isEmpty()) used += Math.min(64, stack.getCount() * 64 / stack.getMaxStackSize());
        }
        return used == 0 ? 0 : 1 + 14 * used / (64 * (INPUTS + 1));
    }

    private ReactorEntity reactor() {
        if (!level.hasChunksAt(worldPosition.offset(-2,-2,-2), worldPosition.offset(2,2,2))) return null;
        var state = getBlockState();
        var back = worldPosition.relative(state.getValue(FACING).getOpposite());
        if (level.getBlockEntity(back) instanceof ReactorEntity core) return core;
        return level.getBlockState(back).is(ReactorContent.chamber.get()) ? ReactorEntity.attached(level, back) : null;
    }

    @Override void serverTick() {
        int supplied = StorageSlots.discharge(getItem(DISCHARGE), sinkTier(), demandedEu());
        if (supplied > 0) insertEu(supplied);
        EnergyNetwork.enqueue(level, worldPosition, this);
        int stock = 0;
        if (eu >= COST) for (int i = 0; i < INPUTS; i++) {
            if (canPlaceItem(i, getItem(i))) stock += getItem(i).getCount();
        }
        ReactorEntity owner = stock > 0 ? reactor() : null;
        setActive(owner != null);
        if (owner != null) {
            var target = rsh ? ReactorPart.RSH_CONDENSATOR : ReactorPart.LZH_CONDENSATOR;
            int repaired = owner.refresh(target, budget(eu, stock));
            if (repaired > 0) {
                eu -= repaired * COST;
                for (int i = 0; i < INPUTS && repaired > 0; i++) {
                    var stack = getItem(i);
                    if (canPlaceItem(i, stack)) {
                        int amount = Math.min(repaired, stack.getCount());
                        stack.shrink(amount);
                        repaired -= amount;
                    }
                }
                setChanged();
            }
        }
        for (int i = INPUTS; i < DISCHARGE; i++) {
            if (canPlaceItem(i, getItem(i))) Upgrades.operate(level, worldPosition, this, i);
        }
    }

    @Override Component status() { return getDefaultName().copy().append(" · " + eu + "/" + CAPACITY + " EU"); }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("ic2Energy", eu);
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        eu = Math.clamp(in.getIntOr("ic2Energy", 0), 0, CAPACITY);
    }
}
