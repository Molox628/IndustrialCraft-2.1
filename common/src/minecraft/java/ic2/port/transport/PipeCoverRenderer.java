package ic2.port.transport;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.architectury.registry.client.rendering.BlockEntityRendererRegistry;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/** PipeModel's 0.1-block cover plates. Only a six-bit mask crosses the network. */
final class PipeCoverRenderer implements BlockEntityRenderer<TransportEntity, PipeCoverRenderer.State> {
    private static final Identifier TEXTURE = Identifier.parse("ic2:textures/block/pipe_side.png");
    static final class State extends BlockEntityRenderState {
        int mask, tint;
    }

    static void register() {
        TransportContent.type.listen(type -> BlockEntityRendererRegistry.<TransportEntity,State>register(
                type, ctx -> new PipeCoverRenderer()));
    }
    @Override public State createRenderState() { return new State(); }
    @Override public boolean shouldRender(TransportEntity tile, Vec3 camera) {
        return tile.coverMask() != 0 && BlockEntityRenderer.super.shouldRender(tile, camera);
    }
    @Override public void extractRenderState(TransportEntity tile, State state, float partial, Vec3 camera,
                                             ModelFeatureRenderer.CrumblingOverlay cracks) {
        BlockEntityRenderer.super.extractRenderState(tile, state, partial, camera, cracks);
        state.mask = tile.coverMask();
        state.tint = tile.getBlockState().getBlock() instanceof TransportContent.Pipe pipe ? pipe.tint : -1;
    }

    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector output, CameraRenderState camera) {
        int light = state.lightCoords, tint = state.tint;
        for (Direction side : Direction.values()) {
            if ((state.mask & 1 << side.ordinal()) == 0) continue;
            pose.pushPose();
            pose.translate(.5f, .5f, .5f);
            switch (side) {
                case UP -> pose.rotateDegrees(Axis.XP, 90);
                case DOWN -> pose.rotateDegrees(Axis.XP, -90);
                case SOUTH -> pose.rotateDegrees(Axis.YP, 180);
                case WEST -> pose.rotateDegrees(Axis.YP, 90);
                case EAST -> pose.rotateDegrees(Axis.YP, -90);
                default -> {}
            }
            pose.translate(-.5f, -.5f, -.5f);
            output.submitCustomGeometry(pose, RenderTypes.entitySolid(TEXTURE),
                    (matrix, vertices) -> plate(matrix, vertices, light, tint));
            pose.popPose();
        }
    }

    private static void plate(PoseStack.Pose pose, VertexConsumer out, int light, int tint) {
        for (Direction face : Direction.values()) {
            // UVs follow world dimensions. The four short edges sample a tenth of the sprite.
            int x = face.getStepX(), y = face.getStepY(), z = face.getStepZ();
            float plane = x + y + z > 0 ? 1 : 0;
            for (int i = 0; i < 4; i++) {
                float u = i == 1 || i == 2 ? 1 : 0;
                float v = i < 2 ? 0 : 1;
                if (z - x - y < 0) u = 1 - u;
                float px = x == 0 ? u : plane;
                float py = y == 0 ? v : plane;
                float pz = z != 0 ? plane : x != 0 ? u : v;
                out.addVertex(pose, px, py, pz * .1f - .0001f)
                        .setColor(tint).setUv(x != 0 ? u * .1f : u, y != 0 ? v * .1f : 1 - v)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,x,y,z);
            }
        }
    }
}
