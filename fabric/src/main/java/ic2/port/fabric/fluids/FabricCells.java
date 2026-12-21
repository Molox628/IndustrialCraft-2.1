package ic2.port.fabric.fluids;

import ic2.port.fluids.ExternalCells;
import ic2.port.fluids.ExternalIntake;
import ic2.port.fluids.NativeCells;
import java.util.Iterator;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.world.item.ItemStack;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;

/** The item context owns the slot, overflow handling, and rollback of nested transfers. */
public final class FabricCells {
    public static void register() {
        FabricTanks.register();
        ic2.port.rotors.BarrelWater.register(new FabricWater());
        ExternalIntake.register(FabricPump::draw);
        var cells = NativeCells.resolve();
        ExternalCells.register((level, pos, face) -> {
            var tank = FluidStorage.SIDED.find(level, pos, face);
            return tank == null ? null : (input, pour, ready) -> transfer(tank, cells, input, pour, ready);
        });
        for (var item : cells.all()) FluidStorage.combinedItemApiProvider(item)
                .register(context -> new Cell(cells, context));
    }

    private static ItemStack transfer(Storage<FluidVariant> tank, NativeCells cells, ItemStack input,
                                      boolean pour, Predicate<ItemStack> ready) {
        if (Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return null;
        var current = cells.read(input);
        if (current == null) return null;
        // Prefer unmodified fluid when both kinds are present. Do not strip components.
        if (current.amount() == 0 || current.amount() < 1000 && !pour) {
            for (boolean marked : new boolean[] {false,true}) for (var view : tank.nonEmptyViews()) {
                var variant = view.getResource();
                if (variant.hasComponents() != marked) continue;
                int room = current.room(variant.getFluid(),variant.getComponentsPatch());
                int available = (int)Math.min(room, view.getAmount() / Cell.UNIT);
                if (available > 0) return manual(tank,cells,input,current,variant,true,available,ready);
            }
        }
        if (current.amount() <= 0) return null;
        return manual(tank,cells,input,current,FluidVariant.of(current.fluid(),current.patch()),false,current.amount(),ready);
    }

    private static ItemStack manual(Storage<FluidVariant> tank, NativeCells cells, ItemStack input,
                                    NativeCells.State current, FluidVariant variant, boolean fill, int available,
                                    Predicate<ItemStack> ready) {
        long limit = available * Cell.UNIT;
        // A Fabric endpoint can accept a fraction of an mB. Abort and retry once at the whole-mB bound.
        for (int attempt = 0; attempt < 2; attempt++) {
            try (var tx = Transaction.openOuter()) {
                long actual = fill ? tank.extract(variant,limit,tx) : tank.insert(variant,limit,tx);
                if (actual < Cell.UNIT || actual > limit) return null;
                if (actual % Cell.UNIT != 0) {
                    limit = actual - actual % Cell.UNIT;
                    continue;
                }
                int moved = (int)(actual / Cell.UNIT);
                var result = cells.write(input,variant.getFluid(),variant.getComponentsPatch(),
                        current.amount() + (fill ? moved : -moved));
                if (result.isEmpty() || !ready.test(result)) return null;
                tx.commit();
                return result;
            }
        }
        return null;
    }

    private record Cell(NativeCells cells, ContainerItemContext context)
            implements Storage<FluidVariant>, StorageView<FluidVariant> {
        static final long UNIT = FluidConstants.BUCKET / 1000;

        private NativeCells.State read() {
            if (context.getAmount() <= 0) return null;
            return cells.read(context.getItemVariant().toStack());
        }
        @Override public FluidVariant getResource() {
            var state = read();
            return state == null || state.amount() == 0 ? FluidVariant.blank()
                    : FluidVariant.of(state.fluid(),state.patch());
        }
        @Override public boolean isResourceBlank() { return getAmount() == 0; }
        @Override public long getAmount() {
            var state = read();
            return state == null ? 0 : state.amount() * UNIT;
        }
        @Override public long getCapacity() { return FluidConstants.BUCKET; }

        private long exchange(FluidVariant variant, long maximum, TransactionContext tx, boolean insert) {
            StoragePreconditions.notBlankNotNegative(variant, maximum);
            if (maximum < UNIT || context.getAmount() <= 0) return 0;
            var source = context.getItemVariant().toStack();
            var state = cells.read(source);
            if (state == null) return 0;
            var fluid = variant.getFluid();
            var patch = variant.getComponentsPatch();
            int available = insert ? state.room(fluid,patch) : state.matches(fluid,patch) ? state.amount() : 0;
            int moved = (int)Math.min(maximum / UNIT, available);
            if (moved == 0) return 0;
            var result = cells.write(source,fluid,patch,state.amount() + (insert ? moved : -moved));
            return !result.isEmpty() && context.exchange(ItemVariant.of(result),1,tx) == 1 ? moved * UNIT : 0;
        }
        @Override public long insert(FluidVariant variant, long maximum, TransactionContext tx) {
            return exchange(variant,maximum,tx,true);
        }
        @Override public long extract(FluidVariant variant, long maximum, TransactionContext tx) {
            return exchange(variant,maximum,tx,false);
        }
        @Override public Iterator<StorageView<FluidVariant>> iterator() {
            return List.<StorageView<FluidVariant>>of(this).iterator();
        }
    }

    private FabricCells() {}
}
