package ic2.port.crops;

import com.mojang.serialization.JsonOps;
import ic2.port.crops.mixin.BiomeClimate;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.MOISTURE;

/** Samples TileEntityCrop's terrain values on their separate 4- and 40-cycle schedules. */
final class CropClimate {
    private static final Map<Biome, Float> DOWNFALL = new WeakHashMap<>();
    private static final TagKey<Biome> SWAMP = biomeTag("is_swamp"), MUSHROOM = biomeTag("is_mushroom"),
            MOUNTAIN = biomeTag("is_mountain"), JUNGLE = biomeTag("is_jungle"),
            FOREST = biomeTag("is_forest"), RIVER = biomeTag("is_river");
    private Crop previous;
    private long measured = Long.MIN_VALUE;
    private int biomeHumidity, humidity, nutrients, air;

    void save(ValueOutput out, Crop current) {
        if (current == null || previous != current) return;
        out.putInt("terrainHumidity", humidity);
        out.putInt("terrainNutrients", nutrients);
        out.putInt("terrainAirQuality", air);
    }

    void restore(ValueInput in, Crop crop) {
        measured = Long.MIN_VALUE;
        previous = null;
        if (crop == null || in.getInt("terrainHumidity").isEmpty() || in.getInt("terrainNutrients").isEmpty()
                || in.getInt("terrainAirQuality").isEmpty()) return;
        previous = crop;
        humidity = Math.clamp(in.getIntOr("terrainHumidity", 0), -20, 32);
        nutrients = Math.clamp(in.getIntOr("terrainNutrients", 0), 0, 24);
        air = Math.clamp(in.getIntOr("terrainAirQuality", 0), 0, 10);
    }

    private static TagKey<Biome> biomeTag(String name) {
        return TagKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("c", name));
    }

    private static float rainfall(Level level, Biome biome) {
        // ClimateSettings is package-private. The network codec carries the actual datapack
        // downfall even for custom biomes, so decode it only once per biome instance.
        return DOWNFALL.computeIfAbsent(biome, value -> Biome.NETWORK_CODEC
                .encodeStart(level.registryAccess().createSerializationContext(JsonOps.INSTANCE), value)
                .result().map(json -> json.getAsJsonObject().get("downfall"))
                .map(number -> number.getAsFloat()).orElse(0f));
    }

    private static boolean swamp(Holder<Biome> biome) {
        return biome.is(SWAMP) || biome.is(Biomes.SWAMP) || biome.is(Biomes.MANGROVE_SWAMP);
    }

    private static int nutrients(Holder<Biome> biome) {
        // IC2Crops.getNutrientBiomeBonus takes the maximum starting at zero, ignoring negative entries.
        if (swamp(biome) || biome.is(BiomeTags.IS_JUNGLE) || biome.is(JUNGLE)) return 10;
        if (biome.is(Biomes.MUSHROOM_FIELDS) || biome.is(MUSHROOM)
                || biome.is(BiomeTags.IS_FOREST) || biome.is(FOREST)) return 5;
        return biome.is(BiomeTags.IS_RIVER) || biome.is(RIVER) ? 2 : 0;
    }

    private static int air(Level level, BlockPos pos) {
        int height = Math.clamp(Math.floorDiv(pos.getY() - 40, 15), 0, 2);
        int fresh = 9;
        for (int dx = -1; dx <= 0; dx++) for (int dz = -1; dz <= 0; dz++) {
            var at = pos.offset(dx, 0, dz);
            if (!level.isLoaded(at)) continue;
            var state = level.getBlockState(at);
            if (state.isSolidRender() || state.getBlock() instanceof CropSticksBlock) fresh--;
        }
        return height + fresh / 2 + (level.canSeeSky(pos.above()) ? 4 : 0);
    }

    Plot.Terrain measure(Level level, BlockPos pos, Plot plot) {
        var biome = level.getBiome(pos.getX(), pos.getY(), pos.getZ());
        long cycle = Math.floorDiv(level.getGameTime() + pos.hashCode(), Plot.INTERVAL);
        boolean planted = previous != plot.crop() || plot.crop() == null;
        if (planted || measured != cycle) {
            if (measured == Long.MIN_VALUE || cycle % 40 == 0) {
                var climate = (BiomeClimate) (Object) biome.value();
                biomeHumidity = Plot.Terrain.humidityBonus(rainfall(level, biome.value()),
                        climate.ic2$temperature(pos, level.getSeaLevel()));
            }
            if (planted || (cycle & 3) == 0) {
                var soil = level.getBlockState(pos.below());
                humidity = biomeHumidity + plot.storedHumidity();
                if (soil.hasProperty(MOISTURE) && soil.getValue(MOISTURE) == 7) humidity += 2;
            }
            if (planted || (cycle & 3) == 3) {
                nutrients = nutrients(biome) + plot.storedNutrients();
                for (int i = 1; i < 5 && level.getBlockState(pos.below(i)).is(Blocks.DIRT); i++) nutrients++;
            }
            if (planted || (cycle & 3) == 2) air = air(level, pos);
            previous = plot.crop();
            measured = cycle;
        }
        // World.getLight(pos) in 1.12 calls Chunk.getLightSubtracted(pos, 0), even at night.
        return new Plot.Terrain(level.getRawBrightness(pos, 0), humidity, nutrients, air,
                swamp(biome) || biome.is(BiomeTags.IS_MOUNTAIN) || biome.is(MOUNTAIN), roots(level, pos, plot.crop()), true);
    }

    private record Metal(String name, TagKey<Block> ore, TagKey<Block> storage) {
        Metal(String name) {
            this(name, TagKey.create(Registries.BLOCK, Identifier.parse("c:ores/" + name)),
                    TagKey.create(Registries.BLOCK, Identifier.parse("c:storage_blocks/" + name)));
        }
        boolean matches(BlockState state) {
            if (state.is(ore) || state.is(storage)) return true;
            var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
            if (!id.getNamespace().equals("minecraft") && !id.getNamespace().equals("ic2")) return false;
            return id.getPath().equals(name + "_block") || id.getPath().equals(name + "_ore")
                    || id.getPath().equals("deepslate_" + name + "_ore");
        }
    }

    private static final Map<Crop, Metal> METALS = Map.of(Crop.FERRU, new Metal("iron"), Crop.AURELIA, new Metal("gold"),
            Crop.CYPRIUM, new Metal("copper"), Crop.PLUMBISCUS, new Metal("lead"),
            Crop.STAGNIUM, new Metal("tin"), Crop.SHINING, new Metal("silver"));

    private static Set<String> roots(Level level, BlockPos pos, Crop crop) {
        if (crop == null) return Set.of();
        var requirement = METALS.get(crop);
        if (requirement == null && crop != Crop.EATINGPLANT && crop != Crop.NETHER_WART && crop != Crop.TERRA_WART)
            return Set.of();
        var roots = new HashSet<String>();
        for (int depth = 1; depth < 5; depth++) {
            var state = level.getBlockState(pos.below(depth));
            if (state.isAir()) break;
            if (state.is(Blocks.SOUL_SAND)) roots.add("soul_sand");
            if (state.is(Blocks.SNOW_BLOCK)) roots.add("snow_block");
            if (state.is(Blocks.LAVA)) roots.add("lava");
            if (requirement != null && requirement.matches(state)) roots.add(requirement.name());
        }
        return roots;
    }
}
