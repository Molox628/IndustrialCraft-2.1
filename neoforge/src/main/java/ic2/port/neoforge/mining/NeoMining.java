package ic2.port.neoforge.mining;

import ic2.port.mining.LaserProtection;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;

public final class NeoMining {
    public static void register() {
        LaserProtection.register((level, player, pos, state, tile) ->
                !NeoForge.EVENT_BUS.post(new BreakBlockEvent(level, pos, state, player)).isCanceled());
    }
    private NeoMining() {}
}
