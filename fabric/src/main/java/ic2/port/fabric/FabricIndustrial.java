package ic2.port.fabric;

import ic2.port.IndustrialContent;
import net.fabricmc.api.ModInitializer;

public final class FabricIndustrial implements ModInitializer {
    @Override public void onInitialize() {
        IndustrialContent.register();
        ic2.port.fabric.items.FabricItems.register();
        ic2.port.fabric.fluids.FabricCells.register();
        ic2.port.fabric.mining.FabricMining.register();
    }
}
