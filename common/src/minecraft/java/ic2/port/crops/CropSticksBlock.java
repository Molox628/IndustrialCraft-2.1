package ic2.port.crops;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class CropSticksBlock extends Block implements EntityBlock {
    static final IntegerProperty FRAME = IntegerProperty.create("frame", 0, Crop.LAST_FRAME);
    private static final VoxelShape SHAPE = Block.box(3.2, -1, 3.2, 12.8, 13.6, 12.8);

    CropSticksBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FRAME, 0));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FRAME);
    }
    static int light(BlockState state) {
        return state.getValue(FRAME) == Crop.REDWHEAT.frame(7) ? 7 : 0;
    }
    @Override protected boolean isSignalSource(BlockState state) { return light(state) != 0; }
    @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return light(state) == 0 ? 0 : 15;
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).getBlock() == Blocks.FARMLAND;
    }
    @Override protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
        if (level.getBlockEntity(pos) instanceof CropEntity crop && crop.plot.seed() != null)
            return SeedBag.create(crop.plot.seed());
        return new ItemStack(CropContent.sticks.get());
    }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
                                              BlockPos pos, Direction side, BlockPos otherPos, BlockState other, RandomSource random) {
        return side == Direction.DOWN && !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState() : state;
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return CropContent.cropType.get().create(pos, state);
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) return null;
        return (world, pos, block, entity) -> { if (entity instanceof CropEntity crop) crop.tick(); };
    }
    @Override protected void attack(BlockState state, Level level, BlockPos pos, Player player) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof CropEntity crop) crop.pick(player);
    }
    @Override protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity,
                                             InsideBlockEffectApplier effects, boolean moved) {
        if (!level.isClientSide() && entity instanceof LivingEntity living && level.getBlockEntity(pos) instanceof CropEntity crop)
            crop.contact(living);
    }
    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (level.getBlockEntity(pos) instanceof CropEntity crop && crop.interact(stack, player, hand))
            return InteractionResult.SUCCESS;
        if (stack.getItem() == CropContent.analyzer.get()) return InteractionResult.PASS;
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof CropEntity crop) crop.harvest(player);
        return InteractionResult.SUCCESS;
    }
}
