package ic2.port.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import dev.architectury.platform.Platform;
import dev.architectury.registry.level.biome.BiomeModifications;
import dev.architectury.registry.registries.DeferredRegister;
import ic2.port.worldgen.WorldRules.Ore;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.feature.Feature;

/** One placement per decorating chunk. The INI controls density, altitude and geometry. */
public record IndustrialOre(Optional<Ore> material, List<WorldRules.Deposit> deposits,
                            List<BlockState> states) implements Feature {
    private static final MapCodec<IndustrialOre> CODEC=Codec.stringResolver(Ore::id, name -> {
        for (var ore:Ore.values()) if (ore.id().equals(name)) return ore;
        return null;
    }).optionalFieldOf("ore").xmap(IndustrialOre::create,IndustrialOre::material);

    private static IndustrialOre create(Optional<Ore> material) {
        // Retain individual ic2:<metal>_ore entries for external data packs.
        List<Ore> metals=material.map(List::of).orElseGet(() -> List.of(Ore.values()));
        return new IndustrialOre(material, metals.stream().map(Ore::settings).toList(),
                metals.stream().map(IndustrialOre::state).toList());
    }

    private static BlockState state(Ore material) {
        return (material==Ore.COPPER ? Blocks.COPPER_ORE :
                BuiltInRegistries.BLOCK.getOptional(id(material.id()+"_ore")).orElseThrow()).defaultBlockState();
    }

    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("ic2",path); }

    public static void register() {
        var features=DeferredRegister.create("ic2",Registries.FEATURE_TYPE);
        features.register("ore",()->CODEC);
        features.register();
        // NeoForge loads data/ic2/neoforge/biome_modifier/ores.json instead.
        if (Platform.isNeoForge()) return;
        BiomeModifications.addProperties(ctx -> ctx.hasTag(BiomeTags.IS_OVERWORLD), (ctx,properties) ->
                properties.getGenerationProperties().addFeature(GenerationStep.Decoration.UNDERGROUND_ORES,
                        ResourceKey.create(Registries.PLACED_FEATURE,id("industrial_ores"))));
    }

    @Override public MapCodec<IndustrialOre> codec() { return CODEC; }

    @Override public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos) {
        var cursor=new BlockPos.MutableBlockPos();
        return OreVeins.populate(deposits,level.getSeed(),pos.getX()>>4,pos.getZ()>>4,
                level.getSeaLevel(),level.getMaxY(),(index,x,y,z) -> {
                    cursor.set(x,y,z);
                    if (!level.isInsideBuildHeight(cursor) || !level.ensureCanWrite(cursor)) return false;
                    var old=level.getBlockState(cursor);
                    if (old.hasBlockEntity() || !(old.is(BlockTags.STONE_ORE_REPLACEABLES)
                            || old.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)
                            || old.is(BlockTags.HEIGHT_SPECIFIC_ORE_REPLACEABLES))) return false;
                    return level.setBlock(cursor,states.get(index),Block.UPDATE_CLIENTS);
                });
    }
}
