package ic2.port.mining;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Notify the loader's real player-break event before replacing a block with laser-specific loot. */
public interface LaserProtection {
    static void register(LaserProtection handler) { MiningContent.protection = handler; }

    boolean allow(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state, BlockEntity tile);

    default void after(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state, BlockEntity tile) {}
}
