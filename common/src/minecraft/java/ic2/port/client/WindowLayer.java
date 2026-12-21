package ic2.port.client;

import java.util.List;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.cuboid.ItemTransforms;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4fc;
import org.joml.Vector3fc;

/** A masked, tinted layer shared by the universal cell and the obscurator. */
record WindowLayer(Material.Baked material, ItemQuads faces, Vector3fc[] extents) {
    static WindowLayer of(Material.Baked material, List<BakedQuad> quads) {
        return new WindowLayer(material, ItemQuads.split(quads), CuboidItemModelWrapper.computeExtents(quads));
    }
    void draw(ItemStackRenderState state, ItemStack stack, ItemDisplayContext display, ItemTransforms transforms,
              Matrix4fc local, int tint) {
        state.appendModelIdentityElement(this);
        state.appendModelIdentityElement(tint);
        if (material.sprite().isAnimated()) state.setAnimated();
        var layer = state.newLayer();
        layer.setLocalTransform(local);
        layer.setItemTransform(transforms.getTransform(display));
        layer.setUsesBlockLight(false);
        layer.setParticleMaterial(material);
        layer.setQuads(faces);
        layer.setExtents(this::extents);
        layer.tintLayers().add(tint);
        if (stack.hasFoil()) layer.setFoilType(ItemStackRenderState.FoilType.STANDARD);
    }
}
