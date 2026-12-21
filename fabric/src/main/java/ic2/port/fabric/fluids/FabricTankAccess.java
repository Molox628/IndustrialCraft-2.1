package ic2.port.fabric.fluids;

import ic2.port.transport.ExternalTank;
import ic2.port.transport.NativeTank;
import java.util.LinkedHashSet;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.Fluid;

record FabricTankAccess(Storage<FluidVariant> storage) implements ExternalTank.Storage {
    private static final long UNIT = NativeTank.unitsPerMilliBucket(FluidConstants.BUCKET);

    static FabricTankAccess find(ServerLevel level, BlockPos pos, Direction side) {
        var storage = FluidStorage.SIDED.find(level, pos, side);
        return storage == null ? null : new FabricTankAccess(storage);
    }

    @Override public Iterable<Fluid> contents() {
        var fluids = new LinkedHashSet<Fluid>();
        if (storage.supportsExtraction()) for (var view : storage.nonEmptyViews()) {
            var value = view.getResource();
            if (!value.hasComponents()) fluids.add(value.getFluid());
        }
        return fluids;
    }

    @Override public int exchange(Fluid fluid, boolean pull, int maximumMb, BooleanSupplier approve) {
        if (Transaction.getLifecycle() != Transaction.Lifecycle.NONE
                || !(pull ? storage.supportsExtraction() : storage.supportsInsertion())) return 0;
        var resource = FluidVariant.of(fluid);
        long limit = maximumMb * UNIT;
        try (var tx = Transaction.openOuter()) {
            long moved = pull ? storage.extract(resource,limit,tx) : storage.insert(resource,limit,tx);
            if (moved < UNIT || moved > limit) return 0;
            // Simulation is rounded down. The second call must reserve exactly that many
            // whole mB, leaving excess droplets in their original storage.
            if (approve != null) {
                if (moved != limit || !approve.getAsBoolean()) return 0;
                tx.commit();
            }
            return (int)(moved / UNIT);
        }
    }
}
