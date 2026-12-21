package ic2.port.crops;

import dev.architectury.registry.client.gui.MenuScreenRegistry;

public final class CropClient {
    public static void register() {
        FarmMenu.type.listen(type -> MenuScreenRegistry.registerScreenFactory(type, FarmScreen::new));
        AnalyzerMenu.type.listen(type -> MenuScreenRegistry.registerScreenFactory(type, AnalyzerScreen::new));
    }
    private CropClient() {}
}
