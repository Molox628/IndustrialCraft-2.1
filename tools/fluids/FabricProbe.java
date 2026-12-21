package ic2test.cells;

import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.SingleFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;

public final class FabricProbe extends Probe implements ModInitializer {
    private static final long UNIT = FluidConstants.BUCKET / 1000;
    private final SingleFluidStorage tank = new SingleFluidStorage() {
        @Override protected long getCapacity(FluidVariant fluid) { return 2 * FluidConstants.BUCKET; }
        @Override public long extract(FluidVariant fluid, long maximum, TransactionContext tx) {
            return super.extract(fluid, limit(maximum), tx);
        }
    };

    private final SingleFluidStorage marked = SingleFluidStorage.withFixedCapacity(FluidConstants.BUCKET, () -> {});

    @Override public void onInitialize() {
        register();
        FabricTanksProbe.install();
        FabricItemsProbe.install();
        FabricWaterProbe.install();
        var storage = new CombinedStorage<FluidVariant, SingleFluidStorage>(List.of(marked, tank));
        FluidStorage.SIDED.registerForBlocks((level, pos, state, entity, side) ->
                offer(pos, side, level.getGameTime()) ? storage : null, Blocks.BARREL);
    }

    @Override void prepareStorage(ServerLevel level) {
        FabricTanksProbe.verify(level);
        FabricItemsProbe.verify(level);
        marked.variant = FluidVariant.of(Fluids.WATER, TankProbe.PATCH);
        marked.amount = FluidConstants.BUCKET;
        tank.variant = FluidVariant.of(Fluids.WATER);
        tank.amount = 1377 * UNIT + 13;
    }

    @Override long storedMb() {
        if (marked.amount != FluidConstants.BUCKET || !marked.variant.hasComponents()) return -1;
        return tank.amount % UNIT == 13 ? tank.amount / UNIT : -1;
    }

    @Override long transfer(SimpleContainer slot, Fluid fluid, boolean insert, int amount, boolean commit,
                            net.minecraft.core.component.DataComponentPatch patch) {
        var context = ContainerItemContext.ofSingleSlot(new SingleStackStorage() {
            @Override protected ItemStack getStack() { return slot.getItem(0); }
            @Override protected void setStack(ItemStack item) { slot.setItem(0, item); }
        });
        var storage = context.find(FluidStorage.ITEM);
        if (storage == null) throw new AssertionError("Missing FluidStorage for " + slot.getItem(0));
        long unit = FluidConstants.BUCKET / 1000;
        var resource = FluidVariant.of(fluid,patch);
        try (var tx = Transaction.openOuter()) {
            long moved;
            try (var child = Transaction.openNested(tx)) {
                moved = insert ? storage.insert(resource, unit * amount, child)
                        : storage.extract(resource, unit * amount, child);
                child.commit();
            }
            if (commit) tx.commit();
            if (moved % unit != 0) throw new AssertionError("Fractional mB transferred: " + moved);
            return moved / unit;
        }
    }
}
