package ic2.port.dynamite;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class DynamiteBlock extends Block implements EntityBlock {
    static final BooleanProperty LINKED = BooleanProperty.create("linked");
    static final EnumProperty<Direction> FACING = EnumProperty.create("facing", Direction.class, d -> d != Direction.DOWN);

    // 1.12.2 BlockDynamite used the old torch's five selection boxes, including its narrower base.
    private static final Map<Direction, VoxelShape> OUTLINE = Map.of(
            Direction.UP, Shapes.box(.4F, 0, .4F, .6F, .6F, .6F),
            Direction.NORTH, Shapes.box(.35F, .2F, .7F, .65F, .8F, 1),
            Direction.SOUTH, Shapes.box(.35F, .2F, 0, .65F, .8F, .3F),
            Direction.WEST, Shapes.box(.7F, .2F, .35F, 1, .8F, .65F),
            Direction.EAST, Shapes.box(0, .2F, .35F, .3F, .8F, .65F));

    DynamiteBlock(Properties props) {
        super(props);
        registerDefaultState(defaultBlockState().setValue(LINKED, false).setValue(FACING, Direction.UP));
    }

    static final class Link extends BlockEntity {
        long token;
        Link(BlockPos pos, BlockState state) { super(DynamiteContent.links.get(), pos, state); }
        @Override protected void saveAdditional(ValueOutput out) {
            super.saveAdditional(out);
            if (token != 0) out.putLong("ic2Link", token);
        }
        @Override protected void loadAdditional(ValueInput in) {
            super.loadAdditional(in);
            token = in.getLongOr("ic2Link", 0);
        }
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Link(pos, state); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LINKED);
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINE.get(state.getValue(FACING));
    }
    @Override protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean data) {
        return new ItemStack(DynamiteContent.normal.get());
    }

    private static boolean supported(Level level, BlockPos pos, Direction face) {
        if (face == Direction.DOWN) return false;
        BlockPos support = pos.relative(face.getOpposite());
        if (!level.isLoaded(support)) return false;
        var state = level.getBlockState(support);
        return state.isSolidRender() && state.isCollisionShapeFullBlock(level, support) && !state.isSignalSource();
    }

    BlockState placement(Level level, BlockPos pos, Direction face) {
        if (supported(level, pos, face)) return defaultBlockState().setValue(FACING, face);
        for (Direction fallback : FACING.getPossibleValues())
            if (supported(level, pos, fallback)) return defaultBlockState().setValue(FACING, fallback);
        return null;
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean piston) {
        if (level instanceof ServerLevel server && previous.getBlock() != this)
            server.scheduleTick(pos, this, 1);
    }
    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
                                             Orientation orientation, boolean piston) {
        if (level instanceof ServerLevel server) check(state, server, pos);
    }
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        check(state, level, pos);
    }
    @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        check(state, level, pos);
    }
    private void check(BlockState state, ServerLevel level, BlockPos pos) {
        if (level.getBlockState(pos).getBlock() != this) return;
        if (level.hasChunksAt(pos.offset(-2, 0, -2), pos.offset(2, 0, 2)) && level.hasNeighborSignal(pos))
            prime(level, pos, null);
        else if (level.isLoaded(pos.relative(state.getValue(FACING).getOpposite()))
                && !supported(level, pos, state.getValue(FACING))) level.removeBlock(pos, false);
    }

    @Override public boolean dropFromExplosion(Explosion explosion) { return false; }
    @Override public void wasExploded(ServerLevel level, BlockPos pos, Explosion explosion) {
        spawn(level, pos, explosion.getIndirectSourceEntity(), Dynamite.CHAIN);
    }
    @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (level instanceof ServerLevel server) spawn(server, pos, player, Dynamite.PLACED);
        return super.playerWillDestroy(level, pos, state, player);
    }
    static boolean prime(ServerLevel level, BlockPos pos, LivingEntity owner) {
        if (!level.getBlockState(pos).is(DynamiteContent.block.get()) || !level.removeBlock(pos, false)) return false;
        spawn(level, pos, owner, Dynamite.PLACED);
        return true;
    }
    private static void spawn(ServerLevel level, BlockPos pos, LivingEntity owner, int fuse) {
        level.addFreshEntity(new DynamiteProjectile(level, true, Vec3.atCenterOf(pos), owner, fuse));
        level.playSound(null, pos, SoundEvents.TNT_PRIMED, SoundSource.BLOCKS, 1, 1);
    }
}
