package ic2.port.equipment;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.architectury.event.events.client.ClientLevelRenderEvent;
import ic2.api.energy.Side;
import ic2.port.materials.WrenchItem;
import ic2.port.transport.TransportContent;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import ic2.port.transport.CoverItem;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Keep the hit and legal faces for this frame only. Rendering never queries live world state. */
final class WrenchOverlay {
    private record Preview(BlockPos pos, Side face, Side hovered, int available) {}
    private static final Map<LevelRenderState, Preview> FRAMES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final float[] BOUNDS = {0, WrenchGeometry.LOW, WrenchGeometry.HIGH, 1};

    static void register() {
        ClientLevelRenderEvent.END_EXTRACTION.register(WrenchOverlay::extract);
        ClientLevelRenderEvent.COLLECT_SUBMITS.register(WrenchOverlay::submit);
    }

    private static void extract(ClientLevelRenderEvent.ExtractionContext context) {
        var frame = context.levelRenderState();
        FRAMES.remove(frame);
        var client = Minecraft.getInstance();
        var player = client.player;
        if (player == null || player.isSpectator() || client.gui.hud.isHidden() || client.gui.screen() != null
                || !(client.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        var pos = hit.getBlockPos();
        if (!context.level().isLoaded(pos)) return;
        var state = context.level().getBlockState(pos);
        if (!WrenchItem.targetable(state)) return;
        boolean pipe = TransportContent.isPipe(state);
        var held = player.getMainHandItem();
        if (!WrenchItem.isPrecision(held) && !(pipe && held.getItem() instanceof CoverItem)) held = player.getOffhandItem();
        if (!WrenchItem.isPrecision(held) && !(pipe && held.getItem() instanceof CoverItem)) return;
        Direction selected = WrenchItem.selected(pos, hit.getDirection(), hit.getLocation());
        if (selected == null) return;
        int available = 0;
        for (Direction face : Direction.values())
            if (pipe ? TransportContent.canTargetPipe(context.level(),pos,face,held) : WrenchItem.accepts(state, face))
                available |= 1 << Side.valueOf(face.name()).ordinal();
        FRAMES.put(frame, new Preview(pos.immutable(), Side.valueOf(hit.getDirection().name()),
                Side.valueOf(selected.name()), available));
    }

    private static void submit(ClientLevelRenderEvent.SubmitContext context) {
        var frame = context.levelRenderState();
        var preview = FRAMES.remove(frame);
        if (preview == null) return;
        var camera = frame.cameraRenderState.pos;
        var pos = preview.pos();
        var pose = context.poseStack();
        pose.pushPose();
        try {
            pose.translate(pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
            context.submitNodeCollector().submitCustomGeometry(pose, RenderTypes.debugQuads(),
                    (matrix, vertices) -> draw(preview, matrix, vertices));
        } finally {
            pose.popPose();
        }
    }

    private static void draw(Preview preview, PoseStack.Pose matrix, VertexConsumer out) {
        for (int row = 0; row < 3; row++) for (int col = 0; col < 3; col++) {
            float u = BOUNDS[col], v = BOUNDS[row], u2 = BOUNDS[col + 1], v2 = BOUNDS[row + 1];
            Side side = WrenchGeometry.segment(preview.face(), (u + u2) / 2, (v + v2) / 2);
            if ((preview.available() & (1 << side.ordinal())) == 0) continue;
            int color = side == preview.hovered() ? 0x8000ff00 : 0x700000ff;
            quad(matrix, out, preview.face(), u, v, u2, v2, color, .001f);
        }
        for (float line : BOUNDS) {
            float min = Math.max(0, line - .003f), max = Math.min(1, line + .003f);
            quad(matrix, out, preview.face(), min, 0, max, 1, 0xb0000000, .002f);
            quad(matrix, out, preview.face(), 0, min, 1, max, 0xb0000000, .002f);
        }
    }

    private static void quad(PoseStack.Pose matrix, VertexConsumer out, Side face,
                             float u, float v, float u2, float v2, int color, float bias) {
        if (face.dz - face.dx - face.dy < 0) {
            float swap = u;
            u = u2;
            u2 = swap;
        }
        vertex(matrix, out, face, u, v, color, bias);
        vertex(matrix, out, face, u2, v, color, bias);
        vertex(matrix, out, face, u2, v2, color, bias);
        vertex(matrix, out, face, u, v2, color, bias);
    }

    private static void vertex(PoseStack.Pose matrix, VertexConsumer out, Side face,
                               float u, float v, int color, float bias) {
        float plane = face.dx + face.dy + face.dz > 0 ? 1 + bias : -bias;
        float x = face.dx == 0 ? u : plane;
        float y = face.dy == 0 ? v : plane;
        float z = face.dz != 0 ? plane : face.dx != 0 ? u : v;
        out.addVertex(matrix, x, y, z).setColor(color);
    }

    private WrenchOverlay() {}
}
