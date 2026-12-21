package ic2.port.boats;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.architectury.registry.client.level.entity.EntityRendererRegistry;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.object.boat.BoatModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.AbstractBoatRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.BoatRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Unit;

public final class BoatClient {
    public static void register() {
        BoatContent.TYPES.forEach((hull, type) -> EntityRendererRegistry.register(type,
                context -> new Renderer(context, hull)));
    }

    /** Original IC2 boat skins on the current animated two-paddle hull. */
    private static final class Renderer extends AbstractBoatRenderer {
        private final BoatModel boat;
        private final Model.Simple water;

        Renderer(EntityRendererProvider.Context context, Hull hull) {
            super(context, Identifier.fromNamespaceAndPath("ic2", "textures/entity/boat/" + hull.name + ".png"));
            boat = new BoatModel(context.bakeLayer(ModelLayers.OAK_BOAT));
            water = new Model.Simple(context.bakeLayer(ModelLayers.BOAT_WATER_PATCH), ignored -> RenderTypes.waterMask());
        }

        @Override protected EntityModel<BoatRenderState> model() { return boat; }

        @Override protected void submitTypeAdditions(BoatRenderState state, PoseStack pose, SubmitNodeCollector output, int light) {
            if (!state.isUnderWater)
                output.submitModel(water, Unit.INSTANCE, pose, texture, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
        }
    }

    private BoatClient() {}
}
