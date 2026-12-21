package ic2.port.client;

import com.mojang.blaze3d.platform.Transparency;
import com.mojang.math.Quadrant;
import com.mojang.serialization.MapCodec;
import ic2.port.fluids.NativeCells;
import ic2.port.transport.TankSprites;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.client.resources.model.cuboid.CuboidFace;
import net.minecraft.client.resources.model.cuboid.FaceBakery;
import net.minecraft.client.resources.model.cuboid.ItemTransforms;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** The second layer of universal_cell, for a fluid with no fixed IC2 item model. */
public final class CellWindow implements ItemModel {
    public static final Identifier ID = Identifier.fromNamespaceAndPath("ic2", "cell_window");
    private static final Identifier SHELL = Identifier.fromNamespaceAndPath("ic2", "item/fluid_cell");
    public static final MapCodec<WindowModel> CODEC = MapCodec.unit(new WindowModel());

    public record WindowModel() implements ItemModel.Unbaked {
        @Override public MapCodec<WindowModel> type() { return CODEC; }
        @Override public void resolveDependencies(ResolvableModel.Resolver resolver) { resolver.markDependency(SHELL); }
        @Override public ItemModel bake(ItemModel.BakingContext context, Matrix4fc transform) {
            return new CellWindow(context.blockModelBaker().getModel(SHELL).getTopTransforms(), transform);
        }
    }

    private final ItemTransforms transforms;
    private final Matrix4fc local;
    // Geometry belongs to this atlas generation only, and never depends on an arbitrary fluid component patch.
    private final Map<TextureAtlasSprite, WindowLayer> surfaces = new ConcurrentHashMap<>();

    private CellWindow(ItemTransforms transforms, Matrix4fc local) {
        this.transforms = transforms;
        this.local = local;
    }

    @Override public void update(ItemStackRenderState state, ItemStack stack, ItemModelResolver resolver,
                                 ItemDisplayContext display, ClientLevel level, ItemOwner owner, int seed) {
        var contents = NativeCells.resolve().read(stack);
        if (contents == null || contents.amount() == 0) return;
        var fluid = TankSprites.resolve(contents.fluid(), contents.patch(), contents.amount());
        if (fluid == null) return; // A storage-only fluid without a sprite shows just the case.
        var surface = surfaces.computeIfAbsent(fluid.sprite(), CellWindow::bakeSurface);
        surface.draw(state, stack, display, transforms, local, fluid.tint());
    }

    // A dynamic sprite cannot be bound while the model graph is baked. Use the vanilla face baker
    // on demand, keeping two faces per sprite without retaining the resource-reload ModelBaker.
    private static final ModelBaker.Interner LOCAL = new ModelBaker.Interner() {
        @Override public Vector3fc vector(Vector3fc vector) { return vector; }
        @Override public BakedQuad.MaterialInfo materialInfo(BakedQuad.MaterialInfo info) { return info; }
    };
    private static final ModelState IDENTITY = new ModelState() {};

    private static WindowLayer bakeSurface(TextureAtlasSprite sprite) {
        var material = new Material.Baked(sprite, true);
        var info = BakedQuad.MaterialInfo.of(material, Transparency.TRANSLUCENT, 0, null, 0);
        var from = new Vector3f(7, 3, 7.6F);
        var to = new Vector3f(9, 13, 8.4F);
        var faces = List.of(
            FaceBakery.bakeQuad(LOCAL, from, to, new CuboidFace.UVs(7, 13, 9, 3), Quadrant.R0,
                    info, Direction.SOUTH, IDENTITY, null),
            FaceBakery.bakeQuad(LOCAL, from, to, new CuboidFace.UVs(9, 13, 7, 3), Quadrant.R0,
                    info, Direction.NORTH, IDENTITY, null));
        return WindowLayer.of(material, faces);
    }
}
