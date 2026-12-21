package ic2.port;

import com.mojang.serialization.MapCodec;
import dev.architectury.platform.Platform;
import dev.architectury.registry.level.biome.BiomeModifications;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import ic2.port.logic.RubberTree;
import ic2.port.worldgen.WorldRules;
import java.util.function.IntUnaryOperator;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;

import static ic2.port.IndustrialContent.id;
import static ic2.port.IndustrialContent.properties;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;

public final class RubberContent {
    private static final TagKey<Biome> SWAMPS = TagKey.create(Registries.BIOME, id("rubber_swamps"));
    private static final TagKey<Biome> FORESTS = TagKey.create(Registries.BIOME, id("rubber_forests"));
    private static final IntegerProperty RESIN = IntegerProperty.create("resin", 0, 2);
    private static final ResourceKey<Feature> TREE = ResourceKey.create(Registries.FEATURE, id("rubber_tree"));
    private static RegistrySupplier<Wood> wood;
    private static RegistrySupplier<LeavesBlock> leaves;
    private static RegistrySupplier<Sapling> sapling;
    private static RegistrySupplier<SoundEvent> tapSound;

    private static BlockBehaviour.Properties block(String name) {
        return BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, id(name)));
    }

    static void register() {
        var blocks = DeferredRegister.create("ic2", Registries.BLOCK);
        var items = DeferredRegister.create("ic2", Registries.ITEM);
        var sounds = DeferredRegister.create("ic2", Registries.SOUND_EVENT);
        var features = DeferredRegister.create("ic2", Registries.FEATURE_TYPE);
        wood = blocks.register("rubber_wood", Wood::new);
        leaves = blocks.register("rubber_leaves", () -> new LeavesBlock(Optional.empty(),
                block("rubber_leaves").sound(net.minecraft.world.level.block.sounds.BlockSoundSets.GRASS).strength(.2f).noOcclusion().randomTicks()));
        sapling = blocks.register("rubber_sapling", Sapling::new);
        for (var block : blocks) {
            String name = block.getId().getPath();
            items.register(name, () -> new BlockItem(block.get(), properties(name).useBlockDescriptionPrefix()));
        }
        items.register("treetap", () -> new Item(properties("treetap").durability(16)) {
            @Override public InteractionResult useOn(UseOnContext context) {
                return tap(context, () -> {
                    if (context.getPlayer() != null)
                        context.getItemInHand().hurtAndBreak(1, context.getPlayer(), context.getHand());
                });
            }
        });
        tapSound = sounds.register("treetap", () -> SoundEvent.createVariableRangeEvent(id("treetap")));
        features.register("rubber_tree", () -> RubberFeature.CODEC);
        blocks.register();
        items.register();
        sounds.register();
        features.register();
        // Mixed chunks can have a non-forest center and an eligible corner.
        if (Platform.isFabric() && WorldRules.Grove.settings().enabled())
            BiomeModifications.addProperties(ctx -> ctx.hasTag(BiomeTags.IS_OVERWORLD),
                    (ctx, props) -> props.getGenerationProperties().addFeature(GenerationStep.Decoration.VEGETAL_DECORATION,
                            ResourceKey.create(Registries.PLACED_FEATURE, id("rubber_trees"))));
    }

    public static InteractionResult tap(UseOnContext context, Runnable pay) {
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var player = context.getPlayer();
        if (!level.isLoaded(pos)) return InteractionResult.FAIL;
        var state = level.getBlockState(pos);
        if (!state.is(wood.get())) return InteractionResult.PASS;
        if (player==null || player.isSpectator() || !player.isAlive() || !player.isWithinBlockInteractionRange(pos,1)
                || !level.mayInteract(player,pos) || !player.mayUseItemAt(pos,context.getClickedFace(),context.getItemInHand())
                || state.getValue(RESIN)==RubberTree.PLAIN || context.getClickedFace()!=state.getValue(HORIZONTAL_FACING))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            var result = RubberTree.tap(state.getValue(RESIN), server.getRandom()::nextInt);
            if (result.state()!=state.getValue(RESIN)
                    && !server.setBlock(pos,state.setValue(RESIN,result.state()),Block.UPDATE_ALL)) return InteractionResult.FAIL;
            if (result.drops()==0) return InteractionResult.FAIL;
            var resin = BuiltInRegistries.ITEM.getOptional(id("resin")).orElseThrow();
            Block.popResourceFromFace(server, pos, context.getClickedFace(), new ItemStack(resin, result.drops()));
            server.playSound(null, pos, tapSound.get(), SoundSource.BLOCKS, 1, 1);
            pay.run();
        }
        return InteractionResult.SUCCESS;
    }

    private static final class Wood extends Block {
        Wood() {
            super(block("rubber_wood").strength(1).randomTicks().sound(net.minecraft.world.level.block.sounds.BlockSoundSets.WOOD));
            registerDefaultState(defaultBlockState().setValue(HORIZONTAL_FACING, Direction.NORTH).setValue(RESIN, 0).setValue(AXIS,Direction.Axis.Y));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(HORIZONTAL_FACING, RESIN, AXIS);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(AXIS,context.getClickedFace().getAxis());
        }
        @Override protected BlockState rotate(BlockState state,Rotation rotation) {
            var result = state.setValue(HORIZONTAL_FACING,rotation.rotate(state.getValue(HORIZONTAL_FACING)));
            var axis = state.getValue(AXIS);
            if (axis == Direction.Axis.Y || rotation==Rotation.NONE || rotation==Rotation.CLOCKWISE_180) return result;
            return result.setValue(AXIS,axis==Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X);
        }
        @Override protected BlockState mirror(BlockState state,Mirror mirror) {
            return state.setValue(HORIZONTAL_FACING,mirror.mirror(state.getValue(HORIZONTAL_FACING)));
        }
        @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            if (state.getValue(RESIN) == RubberTree.DRY && random.nextInt(7) == 0)
                level.setBlock(pos, state.setValue(RESIN, RubberTree.WET), UPDATE_CLIENTS);
        }
    }

    private static final class Sapling extends SaplingBlock {
        Sapling() {
            super(new TreeGrower(WeightedList.of(TREE), WeightedList.of(), WeightedList.of(), TREE),
                    block("rubber_sapling").noCollision().randomTicks().instabreak().sound(net.minecraft.world.level.block.sounds.BlockSoundSets.GRASS));
        }
        @Override protected void randomTick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random) {
            if (!state.canSurvive(level,pos)) {
                level.destroyBlock(pos,true);
            } else if (RubberTree.shouldGrow(level.getMaxLocalRawBrightness(pos.above()),random::nextInt)) {
                advanceTree(level,pos,state,random);
            }
        }
        @Override public boolean isBonemealSuccess(Level level,RandomSource random,BlockPos pos,BlockState state,BonemealSource source) {
            return true;
        }
        @Override public void advanceTree(ServerLevel level,BlockPos pos,BlockState state,RandomSource random) {
            if (!level.getBlockState(pos).is(this)) return;
            for (int x : new int[]{-2,2}) for (int z : new int[]{-2,2})
                if (!level.isLoaded(pos.offset(x,0,z))) return;
            RubberFeature.grow(level,random::nextInt,pos);
        }
    }

    private record RubberFeature(boolean grove) implements Feature {
        private static final WorldRules.Grove SETTINGS = WorldRules.Grove.settings();
        static final MapCodec<RubberFeature> CODEC = com.mojang.serialization.Codec.BOOL.fieldOf("grove")
                .xmap(RubberFeature::new, RubberFeature::grove);
        @Override public MapCodec<RubberFeature> codec() { return CODEC; }
        @Override public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos) {
            if (!grove) return grow(level,random::nextInt,pos);
            if (!SETTINGS.active(level.getLevel().dimension().identifier().toString())) return false;
            int chunkX=pos.getX()>>4, chunkZ=pos.getZ()>>4;
            var center=new BlockPos(chunkX*16+8,level.getSeaLevel(),chunkZ*16+8);
            int swamps=0, forests=0;
            for (int i=0; i<4; i++) {
                var biome=level.getBiome(center.offset((i&1)*15,0,(i>>1)*15));
                if (biome.is(SWAMPS)) swamps |= 1<<i;
                if (biome.is(FORESTS)) forests |= 1<<i;
            }
            if ((swamps|forests)==0) return false;
            var rng=WorldRules.Stream.RUBBER.random(level.getSeed(),chunkX,chunkZ);
            int amount=SETTINGS.attempts(rng,swamps,forests);
            boolean grew=false;
            for (int i=0; i<amount; i++) {
                var candidate=center.offset(rng.nextInt(16),0,rng.nextInt(16));
                // WorldGenRubTree searches for the first non-air block. WORLD_SURFACE_WG can still
                // describe terrain before vegetation, planting short trunks under existing canopies.
                var base=level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE,candidate);
                if (grow(level,rng::nextInt,base)) grew=true;
                else amount-=3;
            }
            return grew;
        }

        private static boolean grow(WorldGenLevel level, IntUnaryOperator random, BlockPos base) {
            if (!sapling.get().defaultBlockState().canSurvive(level, base)) return false;
            if (!level.isInsideBuildHeight(base) || !level.ensureCanWrite(base)) return false;
            var occupant = level.getBlockState(base);
            if (!occupant.isAir() && !occupant.is(sapling.get())
                    && (!occupant.canBeReplaced() || occupant.hasBlockEntity() || !occupant.getFluidState().isEmpty())) return false;
            int room=1;
            while (room<8 && level.isInsideBuildHeight(base.above(room)) && level.isEmptyBlock(base.above(room))) room++;
            var tree = RubberTree.grow(room,random);
            var trunk = tree.sides();
            if (trunk.length == 0) return false;
            for (int h=0; h<trunk.length; h++) {
                var state = wood.get().defaultBlockState();
                if (trunk[h] > 0) state = state.setValue(RESIN, RubberTree.WET)
                        .setValue(HORIZONTAL_FACING, Direction.from2DDataValue(trunk[h]-1));
                level.setBlock(base.above(h),state,Block.UPDATE_CLIENTS);
            }
            for (var leaf : tree.leaves())
                addLeaf(level,base.offset(leaf.x(),leaf.y(),leaf.z()),leaf.distance());
            return true;
        }

        private static void addLeaf(WorldGenLevel level, BlockPos pos, int distance) {
            if (level.isInsideBuildHeight(pos) && level.ensureCanWrite(pos) && level.isEmptyBlock(pos))
                level.setBlock(pos,leaves.get().defaultBlockState().setValue(LeavesBlock.DISTANCE,distance),Block.UPDATE_CLIENTS);
        }
    }

    private RubberContent() {}
}
