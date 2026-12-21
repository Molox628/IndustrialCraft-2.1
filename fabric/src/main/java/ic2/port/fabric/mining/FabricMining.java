package ic2.port.fabric.mining;

import dev.architectury.event.events.common.BlockEvent;
import ic2.port.mining.LaserProtection;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class FabricMining implements LaserProtection {
    public static void register() { LaserProtection.register(new FabricMining()); }

    @Override public boolean allow(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state, BlockEntity tile) {
        // On Fabric, Architectury injects BREAK into ServerPlayerGameMode directly.
        // On NeoForge the native event already dispatches it.
        if (PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, player, pos, state, tile)
                && !BlockEvent.BREAK.invoker().breakBlock(level, pos, state, player).isFalse()) return true;
        // Fabric's cancellation router sends a corrective packet. Simulated players have no client.
        if (player.connection != null)
            PlayerBlockBreakEvents.CANCELED.invoker().onBlockBreakCanceled(level, player, pos, state, tile);
        return false;
    }
    @Override public void after(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state, BlockEntity tile) {
        PlayerBlockBreakEvents.AFTER.invoker().afterBlockBreak(level, player, pos, state, tile);
    }
}
