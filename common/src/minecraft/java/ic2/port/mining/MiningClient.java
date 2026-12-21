package ic2.port.mining;

import dev.architectury.registry.client.gui.MenuScreenRegistry;
import dev.architectury.registry.client.level.entity.EntityRendererRegistry;

public final class MiningClient {
    public static void register() {
        EntityRendererRegistry.<LaserProjectile>register(MiningContent.laser, LaserRenderer::new);
        MiningMenu.type.listen(type -> MenuScreenRegistry.registerScreenFactory(type, MiningScreen::new));
    }
    private MiningClient() {}
}
