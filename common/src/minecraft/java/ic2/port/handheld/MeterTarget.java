package ic2.port.handheld;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;

/** The measured block must remain loaded, within reach and the very same instance. */
record MeterTarget(ServerLevel level, BlockPos pos, Block block, BlockEntity entity) {
    MeterTarget(ServerLevel level, BlockPos pos) {
        this(level, pos, level.getBlockState(pos).getBlock(), level.getBlockEntity(pos));
    }
    boolean valid(Player player) {
        return player.level() == level && player.isAlive() && !player.isSpectator()
                && player.isWithinBlockInteractionRange(pos, 1) && level.isLoaded(pos)
                && level.mayInteract(player, pos) && level.getBlockState(pos).getBlock() == block
                && level.getBlockEntity(pos) == entity;
    }
}
