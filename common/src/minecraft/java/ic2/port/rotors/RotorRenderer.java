package ic2.port.rotors;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import ic2.port.generation.GeneratorEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Unit;
import net.minecraft.world.phys.Vec3;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;

/** Original KineticGeneratorRotor boxes and KineticGeneratorRenderer transform order. */
final class RotorRenderer<T extends BlockEntity> implements BlockEntityRenderer<T, RotorRenderer.State> {
    static final class State extends BlockEntityRenderState {
        Rotor rotor;
        int diameter;
        Direction facing;
        float angle;
    }

    private final Map<Integer, Model.Simple> models = new HashMap<>();
    private final Map<Rotor, Identifier> textures = new EnumMap<>(Rotor.class);

    private final boolean mill;

    RotorRenderer(boolean mill) {
        this.mill=mill;
        if (mill) models.put(2,buildModel(2));
        for (var rotor : Rotor.values()) {
            if (mill && rotor!=Rotor.IRON) continue;
            textures.put(rotor, Identifier.fromNamespaceAndPath("ic2",
                    "textures/entity/rotors/" + rotor.material() + "_rotor_model.png"));
            if (mill) continue;
            models.computeIfAbsent(rotor.diameter, RotorRenderer::buildModel);
            if (rotor.acceptsWater())
                models.computeIfAbsent(rotor.diameter(Rotor.Flow.RIVER), RotorRenderer::buildModel);
        }
    }

    private static Model.Simple buildModel(int diameter) {
        var mesh = new MeshDefinition();
        int i = 0;
        for (var blade : RotorMotion.BLADES) {
            mesh.getRoot().addOrReplaceChild("blade" + i++, CubeListBuilder.create().texOffs(0, 0)
                    .addBox(0, 0, -4, 1, diameter * 8, 8),
                    PartPose.offsetAndRotation(-8, 0, 0, blade.x(), blade.y(), blade.z()));
        }
        return new Model.Simple(LayerDefinition.create(mesh, 32, 256).bakeRoot(), RenderTypes::entityCutout);
    }

    @Override public State createRenderState() { return new State(); }
    // The tips can extend into the view when the gearbox's own section is outside the frustum.
    @Override public boolean shouldRenderOffScreen() { return !mill; }
    @Override public void extractRenderState(T box, State state, float partial, Vec3 camera,
                                             ModelFeatureRenderer.CrumblingOverlay cracks) {
        BlockEntityRenderer.super.extractRenderState(box, state, partial, camera, cracks);
        var motion = box instanceof RotorEntity kinetic ? kinetic.motion()
                : box instanceof GeneratorEntity generator ? generator.rotorMotion() : RotorMotion.EMPTY;
        var level = box.getLevel();
        state.rotor = level == null ? null : motion.rotor();
        if (state.rotor == null) return;
        state.diameter = motion.diameter();
        state.facing = box.getBlockState().getValue(mill ? FACING : HORIZONTAL_FACING);
        state.angle = motion.angleAt(level.getGameTime(), partial);
        state.lightCoords = LightCoordsUtil.getLightCoords(level, state.blockPos.relative(state.facing));
    }

    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector output, CameraRenderState camera) {
        if (state.rotor == null) return;
        pose.pushPose();
        pose.translate(.5f, .5f, .5f);
        switch (state.facing) {
            case NORTH -> pose.rotateDegrees(Axis.YP, -90);
            case EAST -> pose.rotateDegrees(Axis.YP, -180);
            case SOUTH -> pose.rotateDegrees(Axis.YP, -270);
            case UP -> pose.rotateDegrees(Axis.ZP, -90);
            case DOWN -> pose.rotateDegrees(Axis.ZP, 90);
            default -> {} // West is the unrotated negative X axis.
        }
        pose.rotateDegrees(Axis.XP, state.angle);
        pose.translate(-.2f, 0, 0);
        output.submitModel(models.get(state.diameter), Unit.INSTANCE, pose, textures.get(state.rotor),
                state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
    }
}
