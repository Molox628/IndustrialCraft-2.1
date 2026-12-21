package ic2.port.fluids;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/** Pump access to non-IC2 sided storage. No loader handles or transactions survive an operation. */
public final class ExternalIntake {
    public record Draw(String fluid, int amount) {}

    @FunctionalInterface public interface Provider {
        /** Probe up to limit mB, or commit exactly that many mB of the requested fluid. */
        Draw draw(ServerLevel level, BlockPos pos, Direction side, String required, int limit, boolean simulate);
    }

    private static Provider provider;

    public static void register(Provider backend) { provider = backend; }

    public static Draw draw(ServerLevel level, BlockPos pos, Direction side, String required, int limit, boolean simulate) {
        if (provider == null || limit <= 0 || limit > 1000 || !simulate && required.isEmpty()) return null;
        return provider.draw(level, pos, side, required, limit, simulate);
    }

    public static String compatible(Fluid fluid, String required) {
        if (fluid == Fluids.EMPTY) return null;
        var key = BuiltInRegistries.FLUID.getKey(fluid);
        if (key == null || BuiltInRegistries.FLUID.getValue(key) != fluid) return null;
        String id = key.toString();
        return required.isEmpty() || required.equals(id) ? id : null;
    }

    private ExternalIntake() {}
}
