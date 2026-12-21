package ic2.port.rotors;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.commands.FillBiomeCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.MushroomBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.Blocks.*;

/** The six TFBPs operate on loaded columns. A work position always starts at the machine's Y. */
final class Terraforming {
    private static final List<Direction> HORIZONTALS=List.of(Direction.SOUTH,Direction.WEST,Direction.NORTH,Direction.EAST);
    private static final List<Block> WOOD=List.of(OAK_LOG,SPRUCE_LOG,BIRCH_LOG,JUNGLE_LOG,ACACIA_LOG,DARK_OAK_LOG);
    private static Block rubber(String part) {
        return BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("ic2","rubber_"+part)).orElseThrow();
    }
    // The two grass entries are separate chances in Cultivation.init().
    private static final List<Block> PLANTS=List.of(SHORT_GRASS,SHORT_GRASS,FERN,POPPY,DANDELION,TALL_GRASS,ROSE_BUSH,
            SUNFLOWER,OAK_SAPLING,SPRUCE_SAPLING,BIRCH_SAPLING,JUNGLE_SAPLING,ACACIA_SAPLING,DARK_OAK_SAPLING,
            WHEAT,RED_MUSHROOM,BROWN_MUSHROOM,PUMPKIN,MELON,rubber("sapling"));
    private final ServerLevel world;
    private final RandomSource random;

    Terraforming(ServerLevel world,RandomSource random) {
        this.world=world;
        this.random=random;
    }

    boolean apply(Blueprint chip,BlockPos target) {
        if (chip==Blueprint.BLANK || !loaded(target)) return false;
        if (chip==Blueprint.IRRIGATION && random.nextInt(48000)==0) {
            world.getWeatherData().setRaining(true);
            return true;
        }
        boolean solid=chip==Blueprint.CULTIVATION || chip==Blueprint.MUSHROOM;
        int offset=chip==Blueprint.FLATIFICATION || chip==Blueprint.MUSHROOM ? 20 : 10;
        BlockPos pos=surface(target,offset,solid);
        if (pos==null) return false;
        BlockState state=world.getBlockState(pos);
        return switch (chip) {
            case CHILLING -> chill(pos,state);
            case CULTIVATION -> cultivate(pos);
            case DESERTIFICATION -> desert(pos,state);
            case FLATIFICATION -> flatten(pos,state,target.getY());
            case IRRIGATION -> irrigate(pos,state);
            case MUSHROOM -> fungus(pos,true);
            case BLANK -> false;
        };
    }

    private boolean loaded(BlockPos pos) {
        return world.getWorldBorder().isWithinBounds(pos) && world.hasChunkAt(pos);
    }

    private BlockPos surface(BlockPos pos,int above,boolean solid) {
        if (!loaded(pos)) return null;
        var cursor=pos.mutable().setY(Math.min(world.getMaxY(),pos.getY()+above));
        while (cursor.getY()>=world.getMinY()) {
            BlockState state=world.getBlockState(cursor);
            if (solid ? state.isSolidRender() && state.isCollisionShapeFullBlock(world,cursor) : !state.isAir())
                return cursor.immutable();
            cursor.move(Direction.DOWN);
        }
        return null;
    }

    private boolean put(BlockPos at,BlockState state) {
        if (world.isOutsideBuildHeight(at) || !loaded(at) || world.getBlockState(at).hasBlockEntity()) return false;
        return world.setBlockAndUpdate(at,state);
    }

    private boolean put(BlockPos at,Block block) { return put(at,block.defaultBlockState()); }

    /** Upwards replaces the bottom of a continuous run. Downwards searches for the first matching layer. */
    private boolean ground(BlockPos pos,Block from,Block to,boolean upwards) {
        var cursor=pos.mutable();
        while (cursor.getY()>=world.getMinY() && world.getBlockState(cursor).is(from)==upwards)
            cursor.move(Direction.DOWN);
        if (upwards && cursor.getY()==pos.getY()) return false;
        return put(upwards ? cursor.above() : cursor.immutable(),to);
    }

    private boolean snow(BlockPos base) {
        var above=base.above();
        return world.isEmptyBlock(above) && (world.getBlockState(base).is(ICE)
                || SNOW.defaultBlockState().canSurvive(world,above)) && put(above,SNOW);
    }

    private boolean surrounded(BlockPos pos) {
        for (var side:HORIZONTALS) {
            var neighbour=surface(pos.relative(side),16,false);
            if (neighbour==null || neighbour.getY()<pos.getY()) return false;
            var other=world.getBlockState(neighbour);
            if (!other.is(SNOW) && !other.is(SNOW_BLOCK)) {
                snow(neighbour);
                return false;
            }
        }
        return true;
    }

    private boolean chill(BlockPos pos,BlockState state) {
        if (state.is(WATER)) return put(pos,ICE);
        if (state.is(ICE) && world.getBlockState(pos.below()).is(WATER)) return put(pos.below(),ICE);
        if (state.is(SNOW)) {
            if (surrounded(pos)) return put(pos,SNOW_BLOCK);
            int depth=state.getValue(SnowLayerBlock.LAYERS);
            if (depth<8) return put(pos,state.setValue(SnowLayerBlock.LAYERS,depth+1));
        }
        return snow(pos);
    }

    private boolean cultivate(BlockPos pos) {
        if (ground(pos,SAND,DIRT,true)) return true;
        for (int i=0;i<4 && ground(pos,END_STONE,DIRT,true);i++) {}
        BlockState soil=world.getBlockState(pos);
        if (soil.is(DIRT)) return put(pos,GRASS_BLOCK);
        if (!soil.is(GRASS_BLOCK)) return false;
        BlockPos above=pos.above();
        var state=world.getBlockState(above);
        if (!state.isAir() && !(shortGrass(state) && random.nextInt(4)==0)) return false;
        var plant=PLANTS.get(random.nextInt(PLANTS.size()));
        if (plant instanceof DoublePlantBlock) {
            if (above.getY()>=world.getMaxY() || !world.isEmptyBlock(above.above())) return false;
            DoublePlantBlock.placeAt(world,plant.defaultBlockState(),above,Block.UPDATE_ALL);
            return true;
        }
        if (plant==WHEAT && !put(pos,FARMLAND)) return false;
        return state.is(plant) || put(above,plant);
    }

    private static boolean shortGrass(BlockState s) { return s.is(SHORT_GRASS) || s.is(FERN); }
    private static boolean plant(BlockState s) {
        return PLANTS.contains(s.getBlock()) || s.is(BlockTags.SMALL_FLOWERS) || s.is(LILAC) || s.is(PEONY) || s.is(LARGE_FERN);
    }
    private static boolean firstLogs(BlockState s) {
        return s.is(OAK_LOG) || s.is(SPRUCE_LOG) || s.is(BIRCH_LOG) || s.is(JUNGLE_LOG) || s.is(rubber("wood"));
    }

    private boolean desert(BlockPos pos,BlockState state) {
        if (ground(pos,DIRT,SAND,false) || ground(pos,GRASS_BLOCK,SAND,false) || ground(pos,FARMLAND,SAND,false)) {
            ground(pos,DIRT,SAND,false);
            return true;
        }
        if (state.is(WATER) || state.is(SNOW) || state.is(BlockTags.LEAVES) || plant(state)) {
            if (!put(pos,AIR)) return false;
            if (plant(world.getBlockState(pos.above()))) put(pos.above(),AIR);
            return true;
        }
        if (state.is(ICE) || state.is(SNOW_BLOCK)) return put(pos,WATER);
        return (state.is(BlockTags.PLANKS) || firstLogs(state)) && random.nextInt(15)==0 && put(pos,FIRE);
    }

    private boolean flatten(BlockPos pos,BlockState state,int y) {
        if (state.is(SNOW)) {
            pos=pos.below();
            state=world.getBlockState(pos);
        }
        if (pos.getY()<y) return put(pos.above(),DIRT);
        if (pos.getY()==y) return false;
        if (state.is(SNOW_BLOCK) || state.is(ICE) || state.is(GRASS_BLOCK) || state.is(STONE)
                || state.is(GRAVEL) || state.is(SAND) || state.is(DIRT) || state.is(BlockTags.LEAVES)
                || firstLogs(state) || plant(state) && !(state.getBlock() instanceof DoublePlantBlock))
            return put(pos,AIR);
        return false;
    }

    private boolean growthArea(BlockPos pos) {
        return world.hasChunksAt(pos.offset(-8,0,-8),pos.offset(8,0,8))
                && world.getWorldBorder().isWithinBounds(pos.offset(-8,0,-8))
                && world.getWorldBorder().isWithinBounds(pos.offset(8,0,8));
    }

    private boolean irrigate(BlockPos pos,BlockState state) {
        if (ground(pos,SAND,DIRT,true)) {
            ground(pos,SAND,DIRT,true);
            return true;
        }
        if (state.getBlock() instanceof BonemealableBlock plant && !state.hasBlockEntity() && growthArea(pos)
                && plant.isValidBonemealTarget(world,pos,state,BonemealSource.INTERACTION)) {
            plant.performBonemeal(world,random,pos,state,BonemealSource.INTERACTION);
            return true;
        }
        if (shortGrass(state)) {
            for (var side:List.of(Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST)) {
                if (random.nextBoolean()) continue;
                var at=surface(pos.relative(side),0,false);
                if (at==null) continue;
                var target=world.getBlockState(at);
                if (target.is(DIRT) && put(at,GRASS_BLOCK)) return true;
                if (target.is(GRASS_BLOCK) && world.isEmptyBlock(at.above()) && put(at.above(),SHORT_GRASS)) return true;
            }
            return false;
        }
        if (state.is(FIRE)) return put(pos,AIR);
        if (!WOOD.contains(state.getBlock()) || !world.isEmptyBlock(pos.above()) || !put(pos.above(),state)) return false;
        for (var side:HORIZONTALS) {
            var neighbour=pos.relative(side);
            if (!loaded(neighbour)) continue;
            var leaves=world.getBlockState(neighbour);
            if (!leaves.is(BlockTags.LEAVES)) continue;
            for (var face:Direction.values()) {
                if (face==Direction.DOWN) continue;
                var above=pos.above().relative(face);
                if (loaded(above) && world.isEmptyBlock(above)) put(above,leaves);
            }
            break;
        }
        return true;
    }

    private static boolean cap(BlockState s) {
        return s.is(BROWN_MUSHROOM_BLOCK) || s.is(RED_MUSHROOM_BLOCK) || s.is(MUSHROOM_STEM);
    }

    /** Preserve the asymmetric 2 by 2, north-west first search from Mushroom.growBlockWithDependancy. */
    private boolean fungus(BlockPos pos,boolean giant) {
        for (int x=-1;x<=0;x++) for (int z=-1;z<=0;z++) {
            if (!loaded(pos.offset(x,0,z))) continue;
            for (int y=5;y>=-1;y--) {
                var at=pos.offset(x,y,z);
                var state=world.getBlockState(at);
                if (state.isAir()) continue;
                if (giant) {
                    if (state.is(RED_MUSHROOM) || state.is(BROWN_MUSHROOM)) break;
                    if (fungus(at,false)) return true;
                } else {
                    if (state.is(MYCELIUM) || cap(state)) break;
                    if ((state.is(DIRT) || state.is(GRASS_BLOCK)) && put(at,MYCELIUM)) {
                        var biome=world.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.MUSHROOM_FIELDS);
                        FillBiomeCommand.fill(world,at,at,biome);
                        return true;
                    }
                }
            }
        }
        var above=pos.above();
        var plant=world.getBlockState(above);
        if (!giant) {
            var base=world.getBlockState(pos);
            if (!base.is(MYCELIUM) && !(cap(base) && put(pos,MYCELIUM))) return false;
            return (plant.isAir() || shortGrass(plant)) && put(above,random.nextBoolean() ? BROWN_MUSHROOM : RED_MUSHROOM);
        }
        if (!(plant.getBlock() instanceof MushroomBlock block) || !growthArea(above)
                || !block.growMushroom(world,above,plant,random)) return false;
        for (int x=-1;x<=0;x++) for (int z=-1;z<=0;z++) {
            var at=above.offset(x,0,z);
            var adjacent=world.getBlockState(at);
            if (adjacent.is(BROWN_MUSHROOM) || adjacent.is(RED_MUSHROOM)) put(at,AIR);
        }
        return true;
    }
}
