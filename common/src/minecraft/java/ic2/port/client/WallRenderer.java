package ic2.port.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.architectury.registry.client.rendering.BlockEntityRendererRegistry;
import ic2.port.materials.WallEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;

final class WallRenderer implements BlockEntityRenderer<WallEntity, WallRenderer.State> {
    static final class State extends BlockEntityRenderState {
        final PrintedFaces faces = new PrintedFaces();
    }

    static void register() {
        WallEntity.type.listen(type -> BlockEntityRendererRegistry.<WallEntity, State>register(type, ctx -> new WallRenderer()));
    }

    @Override public State createRenderState() { return new State(); }
    @Override public boolean shouldRender(WallEntity wall, Vec3 camera) {
        return !wall.skins().empty() && BlockEntityRenderer.super.shouldRender(wall, camera);
    }
    @Override public void extractRenderState(WallEntity wall, State state, float partial, Vec3 camera,
                                             ModelFeatureRenderer.CrumblingOverlay cracks) {
        BlockEntityRenderer.super.extractRenderState(wall, state, partial, camera, cracks);
        state.faces.extract(wall, wall.skins());
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector output, CameraRenderState camera) {
        state.faces.submit(pose, output);
    }
}
