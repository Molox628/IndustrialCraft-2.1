package ic2.port.fabric.fluids;

import ic2.port.fluids.ExternalIntake;
import ic2.port.fluids.ExternalIntake.Draw;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

final class FabricPump {
    private static final long UNIT = FluidConstants.BUCKET / 1000;

    static Draw draw(ServerLevel level, BlockPos pos, Direction side, String required, int limit, boolean simulate) {
        if (Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return null;
        var storage = FluidStorage.SIDED.find(level, pos, side);
        if (storage == null || !storage.supportsExtraction()) return null;
        for (var view : storage.nonEmptyViews()) {
            var resource = view.getResource();
            if (resource.hasComponents()) continue;
            String id = ExternalIntake.compatible(resource.getFluid(), required);
            if (id == null) continue;
            long moved = extract(storage, resource, limit * UNIT, simulate);
            if (simulate && moved % UNIT != 0) {
                // Retry a fractional response with whole mB. Some storages only release fixed batches.
                long whole = moved / UNIT * UNIT;
                if (whole == 0 || extract(storage, resource, whole, true) != whole) continue;
                moved = whole;
            }
            if (moved > 0) return new Draw(id, (int)(moved / UNIT));
        }
        return null;
    }

    private static long extract(Storage<FluidVariant> storage, FluidVariant fluid, long limit, boolean simulate) {
        try (var tx = Transaction.openOuter()) {
            long moved = storage.extract(fluid, limit, tx);
            if (moved <= 0 || moved > limit) return 0;
            if (!simulate) {
                if (moved != limit) return 0;
                tx.commit();
            }
            return moved;
        }
    }

    private FabricPump() {}
}
