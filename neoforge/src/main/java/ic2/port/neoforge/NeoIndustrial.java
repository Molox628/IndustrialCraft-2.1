package ic2.port.neoforge;

import ic2.port.IndustrialContent;
import net.neoforged.fml.common.Mod;

@Mod("ic2")
public final class NeoIndustrial {
    public NeoIndustrial(net.neoforged.bus.api.IEventBus bus) {
        IndustrialContent.register();
        ic2.port.neoforge.items.NeoItems.register();
        ic2.port.explosion.Explosions.setHooks(new NeoExplosionHooks());
        ic2.port.neoforge.fluids.NeoCells.register(bus);
        ic2.port.neoforge.mining.NeoMining.register();
    }
}
