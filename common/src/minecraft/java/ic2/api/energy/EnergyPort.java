package ic2.api.energy;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * A physical connection in the last completed server tick. A reactor's chamber
 * has its own position but shares its owner's EU budget and node with the core.
 * This is a borrowed view. Do not retain the world or tile after removal.
 */
public record EnergyPort(ServerLevel level, BlockPos pos, BlockEntity owner, EnergyNode node) {}
