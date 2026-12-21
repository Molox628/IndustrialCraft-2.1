package ic2.port.dynamite;

import dev.architectury.registry.client.level.entity.EntityRendererRegistry;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;

public final class DynamiteClient {
    public static void register() {
        EntityRendererRegistry.<DynamiteProjectile>register(DynamiteContent.thrown, ThrownItemRenderer::new);
        EntityRendererRegistry.<DynamiteProjectile>register(DynamiteContent.adhesive, ThrownItemRenderer::new);
    }
    private DynamiteClient() {}
}
