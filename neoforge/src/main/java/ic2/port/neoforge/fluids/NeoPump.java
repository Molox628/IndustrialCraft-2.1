package ic2.port.neoforge.fluids;

import ic2.port.fluids.ExternalIntake;
import ic2.port.fluids.ExternalIntake.Draw;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.transaction.Transaction;

final class NeoPump {
    static Draw draw(ServerLevel level, BlockPos pos, Direction side, String required, int limit, boolean simulate) {
        if (Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return null;
        var handler = Capabilities.Fluid.BLOCK.getCapability(level, pos, null, null, side);
        if (handler == null) return null;
        for (int slot = 0; slot < handler.size(); slot++) {
            var resource = handler.getResource(slot);
            if (resource.isEmpty() || !resource.isComponentsPatchEmpty()) continue;
            String id = ExternalIntake.compatible(resource.getFluid(), required);
            if (id == null) continue;
            try (var tx = Transaction.openRoot()) {
                int moved = handler.extract(resource, limit, tx);
                if (moved <= 0 || moved > limit) continue;
                if (!simulate) {
                    if (moved != limit) return null;
                    tx.commit();
                }
                return new Draw(id, moved);
            }
        }
        return null;
    }

    private NeoPump() {}
}
