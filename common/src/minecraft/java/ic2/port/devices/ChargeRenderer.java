package ic2.port.devices;

import dev.architectury.registry.client.level.entity.EntityRendererRegistry;
import net.minecraft.client.renderer.entity.TntRenderer;

public final class ChargeRenderer {
    public static void register() {
        EntityRendererRegistry.<net.minecraft.world.entity.item.PrimedTnt>register(PrimedCharge.itnt,TntRenderer::new);
        EntityRendererRegistry.<net.minecraft.world.entity.item.PrimedTnt>register(PrimedCharge.nuke,TntRenderer::new);
    }
    private ChargeRenderer() {}
}
