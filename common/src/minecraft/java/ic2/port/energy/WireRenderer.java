package ic2.port.energy;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.architectury.registry.client.rendering.BlockEntityRendererRegistry;
import ic2.port.materials.ConstructionWall;
import ic2.port.client.PrintedFaces;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/** Reuse the loaded foam/wall models so resource packs and obscurator samples also cover cables. */
public final class WireRenderer implements BlockEntityRenderer<WireEntity, WireRenderer.State> {
    private static final BlockDisplayContext DISPLAY = BlockDisplayContext.create();
    private final BlockModelResolver models;
    static final class State extends BlockEntityRenderState {
        final BlockModelRenderState casing = new BlockModelRenderState();
        final PrintedFaces faces = new PrintedFaces();
    }

    private WireRenderer(BlockModelResolver models) { this.models = models; }

    public static void register() {
        EnergyContent.wireType.listen(type -> BlockEntityRendererRegistry.<WireEntity,State>register(
                type, ctx -> new WireRenderer(ctx.blockModelResolver())));
    }

    @Override public State createRenderState() { return new State(); }
    @Override public boolean shouldRender(WireEntity wire, Vec3 camera) {
        return wire.isFoamed() && BlockEntityRenderer.super.shouldRender(wire, camera);
    }
    @Override public void extractRenderState(WireEntity wire, State state, float partial, Vec3 camera,
                                             ModelFeatureRenderer.CrumblingOverlay cracks) {
        BlockEntityRenderer.super.extractRenderState(wire, state, partial, camera, cracks);
        state.casing.clear();
        state.faces.extract(wire, wire.skins());
        if (!wire.isFoamed()) return;
        var skin = wire.casing();
        if (wire.hardened()) {
            if (wire.surface() > 0) {
                String sample = ConstructionWall.SAMPLES.get(wire.surface() - 1);
                skin = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(sample)).defaultBlockState();
            } else skin = ConstructionWall.paint(skin, wire.foamColor());
        }
        models.update(state.casing, skin, DISPLAY);
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector output, CameraRenderState camera) {
        if (state.casing.isEmpty()) return;
        pose.pushPose();
        // Keep the conductor's end caps below the shell on all six sides.
        pose.translate(-.0002f, -.0002f, -.0002f);
        pose.scale(1.0004f, 1.0004f, 1.0004f);
        state.casing.submit(pose, output, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
        state.faces.submit(pose, output);
    }
}
