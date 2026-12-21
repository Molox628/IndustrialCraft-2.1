package ic2.port.client;

import com.mojang.serialization.MapCodec;
import ic2.port.materials.Obscuration;
import ic2.port.materials.Obscurator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.client.resources.model.cuboid.ItemTransforms;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4fc;

/** Display the actual scanned face on the tool, in all item display contexts. */
public final class ObscuratorModel implements ItemModel {
    public static final Identifier ID = Identifier.fromNamespaceAndPath("ic2", "obscurator_preview");
    private static final Identifier TOOL = Identifier.fromNamespaceAndPath("ic2", "item/obscurator");
    public static final MapCodec<Preview> CODEC = MapCodec.unit(new Preview());

    public record Preview() implements ItemModel.Unbaked {
        @Override public MapCodec<Preview> type() { return CODEC; }
        @Override public void resolveDependencies(ResolvableModel.Resolver resolver) { resolver.markDependency(TOOL); }
        @Override public ItemModel bake(ItemModel.BakingContext context, Matrix4fc transform) {
            return new ObscuratorModel(context.blockModelBaker().getModel(TOOL).getTopTransforms(), transform);
        }
    }

    public static void register() {
        Obscurator.install(SampledFace::colors);
        WallRenderer.register();
    }

    private record Key(SampledFace face, int layer) {}
    private final Map<Key, WindowLayer> surfaces = new ConcurrentHashMap<>();
    private final ItemTransforms transforms;
    private final Matrix4fc local;

    private ObscuratorModel(ItemTransforms transforms, Matrix4fc local) {
        this.transforms = transforms;
        this.local = local;
    }

    @Override public void update(ItemStackRenderState state, ItemStack stack, ItemModelResolver resolver,
                                 ItemDisplayContext display, ClientLevel level, ItemOwner owner, int seed) {
        var sample = Obscuration.Sample.read(stack);
        if (sample == null) return;
        var faces = SampledFace.get(sample.state(), sample.side());
        if (faces.size() != sample.colors().size()) return;
        state.ensureCapacity(faces.size());
        for (int i = 0; i < faces.size(); i++) {
            var layer = surfaces.computeIfAbsent(new Key(faces.get(i), i), key ->
                    WindowLayer.of(new Material.Baked(key.face.sprite(), false), key.face.preview(key.layer)));
            layer.draw(state, stack, display, transforms, local, sample.colors().get(i));
        }
    }
}
