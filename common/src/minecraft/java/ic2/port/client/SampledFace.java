package ic2.port.client;

import ic2.port.materials.Obscuration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FaceInfo;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** ItemObscurator used the diagonal from the face corner nearest the block origin.
 * Read that diagonal from the resolved model, preserving mirrored UVs and each tint index. */
record SampledFace(TextureAtlasSprite sprite, int tint, long start, long end) {
    // Weak model keys allow textures to be collected on a resource-pack reload.
    private static final Map<BlockStateModel, Map<Direction, List<SampledFace>>> CACHE = new WeakHashMap<>();

    static List<SampledFace> get(BlockState state, Direction side) {
        var models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        var model = models.get(state);
        if (model == models.missingModel()) return List.of();
        synchronized (CACHE) {
            var bySide = CACHE.computeIfAbsent(model, ignored -> new EnumMap<>(Direction.class));
            return bySide.computeIfAbsent(side, face -> read(model, face));
        }
    }

    private static List<SampledFace> read(BlockStateModel model, Direction side) {
        var parts = new ArrayList<BlockStateModelPart>();
        model.collectParts(RandomSource.create(0L), parts);
        var faces = new ArrayList<SampledFace>();
        for (var part : parts) for (var quad : part.getQuads(side)) {
            if (quad.direction() != side || quad.materialInfo().layer() == ChunkSectionLayer.TRANSLUCENT) continue;
            int corner = firstCorner(quad, side);
            if (corner < 0) continue;
            var material = quad.materialInfo();
            faces.add(new SampledFace(material.sprite(), material.tintIndex(),
                    quad.packedUV(corner), quad.packedUV((corner + 2) & 3)));
            if (faces.size() > Obscuration.MAX_LAYERS) return List.of();
        }
        return List.copyOf(faces);
    }

    private static int firstCorner(BakedQuad quad, Direction side) {
        var origin = new Vector3f(Math.max(0, side.getStepX()), Math.max(0, side.getStepY()), Math.max(0, side.getStepZ()));
        var first = new Vector3f(quad.position1()).sub(quad.position0());
        var last = new Vector3f(quad.position3()).sub(quad.position0());
        if (Math.abs(first.lengthSquared() - 1) > .0001f || Math.abs(last.lengthSquared() - 1) > .0001f
                || new Vector3f(quad.position3()).sub(quad.position2()).add(first).lengthSquared() > .000001f
                || first.cross(last).sub(side.getStepX(), side.getStepY(), side.getStepZ()).lengthSquared() > .000001f)
            return -1;
        for (int i = 0; i < 4; i++) if (quad.position(i).distanceSquared(origin) < .000001f) return i;
        return -1;
    }

    static List<Integer> colors(Level level, BlockPos pos, Direction side) {
        if (!(level instanceof ClientLevel client)) return List.of();
        var state = level.getBlockState(pos);
        var palette = Minecraft.getInstance().getBlockColors();
        var result = new ArrayList<Integer>();
        for (var layer : get(state, side)) {
            var source = layer.tint < 0 ? null : palette.getTintSource(state, layer.tint);
            int color = source == null ? -1 : source.colorInWorld(state, client, pos);
            result.add((color & 0xff000000) == 0 ? color | 0xff000000 : color);
        }
        return List.copyOf(result);
    }

    private long uv(float u, float v) {
        float left = UVPair.unpackU(start), bottom = UVPair.unpackV(start);
        return UVPair.pack(left + u * (UVPair.unpackU(end) - left), bottom + v * (UVPair.unpackV(end) - bottom));
    }

    private BakedQuad rectangle(Direction normal, Vector3fc from, Vector3fc to, boolean item, int index) {
        var info = FaceInfo.fromFacing(normal);
        var vertices = new Vector3fc[4];
        var uvs = new long[4];
        for (int i = 0; i < 4; i++) {
            var point = info.getVertexInfo(i).select(from, to);
            if (item) {
                uvs[i] = uv((point.x - 2) / 8, (point.y - 6) / 8);
                point.div(16);
            } else {
                uvs[i] = uv(normal.getAxis() == Direction.Axis.X ? point.z : point.x,
                        normal.getAxis() == Direction.Axis.Y ? point.z : point.y);
                float offset = .001f + index * .00005f;
                point.add(normal.getStepX() * offset, normal.getStepY() * offset, normal.getStepZ() * offset);
            }
            vertices[i] = point;
        }
        var material = BakedQuad.MaterialInfo.of(new Material.Baked(sprite, false), sprite.transparency(),
                item ? 0 : index, null, 0);
        return new BakedQuad(vertices[0], vertices[1], vertices[2], vertices[3],
                uvs[0], uvs[1], uvs[2], uvs[3], normal, material);
    }

    BakedQuad wall(Direction normal, int index) {
        return rectangle(normal, new Vector3f(), new Vector3f(1), false, index);
    }

    List<BakedQuad> preview(int index) {
        // The alpha > 128 region of obscurator_mask.png is 16 by 16 at (4,4) in a 32-square
        // image, excluding the four corner pixels. Emit the three rectangles on both faces.
        var result = new ArrayList<BakedQuad>(6);
        float z = .501f + index * .001f;
        for (var side : List.of(Direction.NORTH, Direction.SOUTH)) {
            result.add(rectangle(side, new Vector3f(2.5f, 6, 8-z), new Vector3f(9.5f, 14, 8+z), true, index));
            result.add(rectangle(side, new Vector3f(2, 6.5f, 8-z), new Vector3f(2.5f, 13.5f, 8+z), true, index));
            result.add(rectangle(side, new Vector3f(9.5f, 6.5f, 8-z), new Vector3f(10, 13.5f, 8+z), true, index));
        }
        return List.copyOf(result);
    }
}
