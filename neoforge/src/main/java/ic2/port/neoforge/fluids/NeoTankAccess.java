package ic2.port.neoforge.fluids;

import ic2.port.transport.ExternalTank;
import ic2.port.transport.NativeTank;
import java.util.LinkedHashSet;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidInstance;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

record NeoTankAccess(ResourceHandler<FluidResource> storage) implements ExternalTank.Storage {
    private static final long UNIT = NativeTank.unitsPerMilliBucket(FluidInstance.BUCKET_VOLUME);

    static NeoTankAccess find(ServerLevel level, BlockPos pos, Direction side) {
        var storage = Capabilities.Fluid.BLOCK.getCapability(level, pos, null, null, side);
        return storage == null ? null : new NeoTankAccess(storage);
    }

    @Override public Iterable<Fluid> contents() {
        var fluids = new LinkedHashSet<Fluid>();
        for (int i = 0; i < storage.size(); i++) {
            var value = storage.getResource(i);
            if (!value.isEmpty() && value.isComponentsPatchEmpty()) fluids.add(value.getFluid());
        }
        return fluids;
    }

    @Override public int exchange(Fluid fluid, boolean pull, int maximumMb, BooleanSupplier approve) {
        if (Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return 0;
        var resource = FluidResource.of(fluid);
        int limit = (int) Math.min(Integer.MAX_VALUE, maximumMb * UNIT);
        try (var tx = Transaction.openRoot()) {
            int moved = pull ? storage.extract(resource,limit,tx) : storage.insert(resource,limit,tx);
            if (moved < UNIT || moved > limit) return 0;
            if (approve != null) {
                if (moved != maximumMb * UNIT || !approve.getAsBoolean()) return 0;
                tx.commit();
            }
            return (int)(moved / UNIT);
        }
    }
}
