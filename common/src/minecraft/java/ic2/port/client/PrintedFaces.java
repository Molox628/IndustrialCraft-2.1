package ic2.port.client;

import com.mojang.blaze3d.vertex.PoseStack;
import ic2.port.materials.Obscuration;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Shared additive face renderer for walls and hardened cable foam. */
public final class PrintedFaces {
    private record Part(List<BakedQuad> quads, Material.Baked particleMaterial, int materialFlags) implements BlockStateModelPart {
        @Override public List<BakedQuad> getQuads(Direction side) { return side == null ? quads : List.of(); }
        @Override public boolean useAmbientOcclusion() { return false; }
    }
    private record Draw(List<BlockStateModelPart> parts, int[] colors, int light) {}
    private final List<Draw> draws = new ArrayList<>(6);
    private static final Map<List<SampledFace>, Map<Direction, List<BlockStateModelPart>>> CACHE = new WeakHashMap<>();

    private static synchronized List<BlockStateModelPart> parts(List<SampledFace> layers, Direction side) {
        // Identical copies share geometry. Per-position light and recorded colours stay in Draw.
        var bySide = CACHE.computeIfAbsent(layers, ignored -> new EnumMap<>(Direction.class));
        return bySide.computeIfAbsent(side, direction -> {
            var quads = new ArrayList<BakedQuad>(layers.size());
            int flags = 0;
            for (int i = 0; i < layers.size(); i++) {
                var quad = layers.get(i).wall(direction, i);
                flags |= quad.materialInfo().flags();
                quads.add(quad);
            }
            return List.of(new Part(List.copyOf(quads), new Material.Baked(layers.getFirst().sprite(), false), flags));
        });
    }

    public void extract(BlockEntity tile, Obscuration skins) {
        draws.clear();
        var level = tile.getLevel();
        if (level == null || skins.empty()) return;
        for (var pair : skins.sides().entrySet()) {
            var side = pair.getKey();
            var neighbor = tile.getBlockPos().relative(side);
            if (!level.isLoaded(neighbor)
                    || !Block.shouldRenderFace(tile.getBlockState(), level.getBlockState(neighbor), side)) continue;
            var sample = pair.getValue();
            if (!sample.valid()) continue;
            var faces = SampledFace.get(sample.state(), sample.side());
            if (faces.size() != sample.colors().size()) continue;
            int[] colors = new int[faces.size()];
            for (int i = 0; i < faces.size(); i++) colors[i] = sample.colors().get(i);
            draws.add(new Draw(parts(faces, side), colors, LightCoordsUtil.getLightCoords(level, neighbor)));
        }
    }

    public void submit(PoseStack pose, SubmitNodeCollector output) {
        for (var draw : draws) output.submitBlockModel(pose, Sheets.cutoutBlockItemSheet(), draw.parts, draw.colors,
                draw.light, OverlayTexture.NO_OVERLAY, 0);
    }
}
