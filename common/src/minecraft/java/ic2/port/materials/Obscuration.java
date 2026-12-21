package ic2.port.materials;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Save the visual block state and selected side only. Source block entity data is never read. */
public final class Obscuration {
    public static final int MAX_LAYERS = 8;
    private static final String SAMPLE = "ic2Sample";
    private static final String SIDES = "ic2Faces";

    public record Sample(BlockState state, Direction side, List<Integer> colors) {
        public Sample { colors = List.copyOf(colors); }
        public static final Codec<Sample> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockState.CODEC.fieldOf("state").forGetter(Sample::state),
                Direction.CODEC.fieldOf("side").forGetter(Sample::side),
                Codec.INT.listOf(1, MAX_LAYERS).fieldOf("colors").forGetter(Sample::colors)
        ).apply(i, Sample::new));

        public boolean valid() {
            return !state.isAir() && state.getRenderShape() == RenderShape.MODEL
                    && !colors.isEmpty() && colors.size() <= MAX_LAYERS;
        }

        public static Sample read(ItemStack stack) {
            var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            if (tag.contains(SAMPLE)) return CODEC.parse(NbtOps.INSTANCE, tag.get(SAMPLE)).result()
                    .filter(Sample::valid).orElse(null);
            // Prior worlds stored a single material id and had no source side.
            int index = tag.getIntOr("ic2Surface", 0);
            if (index < 1 || index > ConstructionWall.SAMPLES.size()) return null;
            var block = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(ConstructionWall.SAMPLES.get(index - 1)));
            return new Sample(block.defaultBlockState(), Direction.NORTH, List.of(-1));
        }

        public void write(ItemStack stack) {
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
                tag.remove("ic2Surface");
                tag.store(SAMPLE, CODEC, this);
            });
        }
    }

    private static final Codec<Map<Direction, Sample>> CODEC = Codec.unboundedMap(Direction.CODEC, Sample.CODEC);
    private Map<Direction, Sample> sides = Map.of();

    public Map<Direction, Sample> sides() { return sides; }
    public boolean empty() { return sides.isEmpty(); }
    public void clear() { sides = Map.of(); }
    public void copy(Obscuration other) { sides = other.sides; }

    public boolean apply(Direction side, Sample sample) {
        if (!sample.valid() || sample.equals(sides.get(side))) return false;
        var updated = new EnumMap<Direction, Sample>(Direction.class);
        updated.putAll(sides);
        updated.put(side, sample);
        sides = Map.copyOf(updated);
        return true;
    }

    public void save(ValueOutput out) { if (!empty()) out.store(SIDES, CODEC, sides); }
    public void sync(CompoundTag tag) { if (!empty()) tag.store(SIDES, CODEC, sides); }
    public void load(ValueInput in) {
        clear();
        // An absent add-on should only invalidate its own sides, not the whole wall.
        var tag = in.read(SIDES, CompoundTag.CODEC).orElse(null);
        if (tag == null) return;
        var loaded = new EnumMap<Direction, Sample>(Direction.class);
        for (var side : Direction.values()) {
            var face = tag.get(side.getSerializedName());
            if (face != null) Sample.CODEC.parse(NbtOps.INSTANCE, face).result()
                    .filter(Sample::valid).ifPresent(sample -> loaded.put(side, sample));
        }
        sides = Map.copyOf(loaded);
    }
}
