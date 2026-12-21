package ic2.port.mining;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/** RenderCrossed from 2.8.222: two crossed, double-sided strips and a square tail. */
final class LaserRenderer extends EntityRenderer<LaserProjectile, LaserRenderer.State> {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("ic2", "textures/entity/laser.png");
    private static final float SCALE = .05625f, V = 5f / 32;

    static final class State extends EntityRenderState {
        float yaw, pitch;
    }

    LaserRenderer(EntityRendererProvider.Context context) { super(context); }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(LaserProjectile beam, State state, float partialTick) {
        super.extractRenderState(beam, state, partialTick);
        var direction = beam.getDeltaMovement();
        state.yaw = (float)Math.toDegrees(Math.atan2(direction.x, direction.z));
        state.pitch = (float)Math.toDegrees(Math.atan2(direction.y, direction.horizontalDistance()));
    }

    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector output, CameraRenderState camera) {
        pose.pushPose();
        pose.rotateDegrees(Axis.YP, state.yaw - 90);
        pose.rotateDegrees(Axis.ZP, state.pitch);
        pose.rotateDegrees(Axis.XP, 45);
        pose.scale(SCALE, SCALE, SCALE);
        pose.translate(-4, 0, 0);
        int light = state.lightCoords;
        var material = RenderTypes.entityCutoutCull(TEXTURE);
        output.submitCustomGeometry(pose, material, (matrix, vertices) -> tail(matrix, vertices, light));
        for (int i = 0; i < 4; i++) {
            pose.rotateDegrees(Axis.XP, 90);
            output.submitCustomGeometry(pose, material, (matrix, vertices) -> strip(matrix, vertices, light));
        }
        pose.popPose();
        super.submit(state, pose, output, camera);
    }

    private static void tail(PoseStack.Pose pose, VertexConsumer out, int light) {
        for (int sign = -1; sign <= 1; sign += 2) for (int i = 0; i < 4; i++) {
            float u = i == 1 || i == 2 ? 1 : 0;
            float v = i >= 2 ? 1 : 0;
            out.addVertex(pose, -7, sign * (2 - 4 * v), 4 * u - 2)
                    .setColor(-1).setUv(u * V, (1 + v) * V)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, sign, 0, 0);
        }
    }

    private static void strip(PoseStack.Pose pose, VertexConsumer out, int light) {
        for (int i = 0; i < 4; i++) {
            float u = i == 1 || i == 2 ? 1 : 0;
            float v = i >= 2 ? 1 : 0;
            out.addVertex(pose, 16 * u - 8, 4 * v - 2, 0)
                    .setColor(-1).setUv(u * .5f, v * V)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 0, 1);
        }
    }
}
