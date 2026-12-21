package ic2.port.neoforge;

import ic2.port.explosion.Explosions;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ServerExplosion;
import net.neoforged.neoforge.event.EventHooks;

/** Architectury receives both events through the NeoForge bus on this loader. */
final class NeoExplosionHooks implements Explosions.Hooks {
    @Override public boolean canceled(ServerLevel level,ServerExplosion event) {
        return EventHooks.onExplosionStart(level,event);
    }
    @Override public void detonate(ServerLevel level,ServerExplosion event,List<Entity> entities,List<BlockPos> blocks) {
        EventHooks.onExplosionDetonate(level,event,entities,blocks);
    }
}
