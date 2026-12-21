package ic2.port.devices;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.architectury.registry.client.rendering.BlockEntityRendererRegistry;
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

/** ModelPersonalChest and TileEntityPersonalChestRenderer. The cabinet is the original JSON model. */
public final class SafeRenderer implements BlockEntityRenderer<DeviceEntity,SafeRenderer.State> {
    private static final Identifier TEXTURE=Identifier.parse("ic2:textures/entity/newsafe.png");
    private final Model.Simple door;

    static final class State extends BlockEntityRenderState {
        Direction facing;
        float angle;
    }

    public static void register() {
        DeviceContent.type.listen(type -> BlockEntityRendererRegistry.<DeviceEntity,State>register(type,ctx -> new SafeRenderer()));
    }
    private SafeRenderer() {
        var mesh=new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("door",CubeListBuilder.create().texOffs(30,0)
                .addBox(2,1,2,12,14,1,true),PartPose.ZERO);
        door=new Model.Simple(LayerDefinition.create(mesh,64,64).bakeRoot(),RenderTypes::entityCutout);
    }

    @Override public State createRenderState() { return new State(); }
    @Override public boolean shouldRender(DeviceEntity tile,Vec3 camera) {
        return tile.door!=null && BlockEntityRenderer.super.shouldRender(tile,camera);
    }
    @Override public void extractRenderState(DeviceEntity tile,State state,float partial,Vec3 camera,
                                             ModelFeatureRenderer.CrumblingOverlay cracks) {
        BlockEntityRenderer.super.extractRenderState(tile,state,partial,camera,cracks);
        var level=tile.getLevel();
        if (tile.door==null || level==null) { state.facing=null; return; }
        state.facing=tile.getBlockState().getValue(HORIZONTAL_FACING);
        state.angle=tile.door.angle(partial);
        state.lightCoords=LightCoordsUtil.getLightCoords(level,state.blockPos.relative(state.facing));
    }
    @Override public void submit(State state,PoseStack pose,SubmitNodeCollector output,CameraRenderState camera) {
        if (state.facing==null) return;
        pose.pushPose();
        pose.translate(.5f,0,.5f);
        switch (state.facing) {
            case SOUTH -> pose.rotateDegrees(Axis.YP,180);
            case WEST -> pose.rotateDegrees(Axis.YP,90);
            case EAST -> pose.rotateDegrees(Axis.YP,-90);
            default -> {}
        }
        pose.translate(.34375f,0,-.34375f);
        pose.rotateDegrees(Axis.YP,state.angle);
        pose.translate(-.84375f,0,-.15625f);
        output.submitModel(door,Unit.INSTANCE,pose,TEXTURE,state.lightCoords,OverlayTexture.NO_OVERLAY,0);
        pose.popPose();
    }
}
