package ic2.port.materials;

import dev.architectury.registry.registries.RegistrySupplier;
import ic2.api.energy.EnergyNode;
import ic2.api.energy.Side;
import ic2.port.EnergyNetwork;
import ic2.port.energy.EnergizedItem;
import ic2.port.energy.WireEntity;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

final class LuminatorBlock extends BaseEntityBlock {
    static RegistrySupplier<BlockEntityType<Lamp>> type;
    private static final Map<Direction, VoxelShape> PLATES = Map.of(
        Direction.NORTH, box(0,0,15,16,16,16), Direction.SOUTH, box(0,0,0,16,16,1),
        Direction.WEST, box(15,0,0,16,16,16), Direction.EAST, box(0,0,0,1,16,16),
        Direction.DOWN, box(0,15,0,16,16,16), Direction.UP, box(0,0,0,16,1,16));

    LuminatorBlock(Properties settings) {
        super(settings.noOcclusion().requiresCorrectToolForDrops().strength(5,10)
                .pushReaction(PushReaction.IMMOVEABLE).lightLevel(state -> state.getValue(LIT) ? 15 : 0));
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(LIT,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(FACING,LIT);
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return PLATES.get(state.getValue(FACING));
    }
    @Override protected VoxelShape getEntityInsideCollisionShape(BlockState state, BlockGetter level, BlockPos pos, Entity entity) {
        // Legacy onEntityCollision covered the cell in front of the solid plate.
        return Shapes.block();
    }
    @Override protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity,
                                           InsideBlockEffectApplier effects, boolean movement) {
        if (!level.isClientSide() && state.getValue(LIT) && entity instanceof Monster)
            entity.igniteForSeconds(entity.typeHolder().is(EntityTypeTags.UNDEAD) ? 20 : 10);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING,context.getClickedFace());
    }
    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING,rotation.rotate(state.getValue(FACING)));
    }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING,mirror.mirror(state.getValue(FACING)));
    }
    @Override protected boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        Direction face = state.getValue(FACING);
        BlockPos rear = pos.relative(face.getOpposite());
        if (!world.hasChunkAt(rear)) return true;
        BlockState other = world.getBlockState(rear);
        if (other.isFaceSturdy(world,rear,face)) return true;
        if (!other.hasBlockEntity()) return false;
        BlockEntity owner = world.getBlockEntity(rear);
        return owner instanceof WireEntity || owner instanceof EnergyNode node && node.sourceTier() >= 0;
    }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,
            BlockPos pos,Direction side,BlockPos neighbor,BlockState other,RandomSource random) {
        return side == state.getValue(FACING).getOpposite() && !canSurvive(state,level,pos)
                ? Blocks.AIR.defaultBlockState() : state;
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level.getBlockEntity(pos) instanceof Lamp lamp ? lamp.power.comparator() : 0;
    }
    @Override public Lamp newBlockEntity(BlockPos pos,BlockState state) { return type.get().create(pos,state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual) {
        return level.isClientSide() ? null : createTickerHelper(actual,type.get(),Lamp::tick);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return activate(level,pos,player,ItemStack.EMPTY);
    }
    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                      Player player, InteractionHand hand, BlockHitResult hit) {
        return activate(level,pos,player,stack);
    }
    private InteractionResult activate(Level level,BlockPos pos,Player player,ItemStack stack) {
        if (player.isSpectator() || !level.mayInteract(player,pos)) return InteractionResult.FAIL;
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof Lamp lamp) {
            int moved = EnergizedItem.manualDischarge(stack,lamp.sinkTier(),lamp.power.manualSpace());
            if (moved > 0) {
                lamp.power.insert(moved,true);
                player.getInventory().setChanged();
                lamp.setChanged();
            } else lamp.invert();
        }
        return InteractionResult.SUCCESS;
    }

    static final class Lamp extends BlockEntity implements EnergyNode {
        private final Luminator power = new Luminator();
        Lamp(BlockPos pos,BlockState state) { super(type.get(),pos,state); }

        @Override public int sinkTier() { return 1; }
        @Override public int demandedEu() { return power.demand(); }
        @Override public boolean acceptsFrom(Side side) {
            return side == Side.valueOf(getBlockState().getValue(FACING).getOpposite().name());
        }
        @Override public void insertEu(int amount) { power.insert(amount,false); setChanged(); }
        boolean invert() {
            power.invert();
            setChanged();
            return true;
        }
        @Override protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            power.restore(input.getIntOr("ic2QuarterEu",0),input.getBooleanOr("invert",false));
        }
        @Override protected void saveAdditional(ValueOutput output) {
            super.saveAdditional(output);
            output.putInt("ic2QuarterEu",power.quarters());
            output.putBoolean("invert",power.inverted());
        }
        static void tick(Level level,BlockPos pos,BlockState state,Lamp lamp) {
            if (!state.canSurvive(level,pos)) {
                level.destroyBlock(pos,true);
                return;
            }
            boolean active = lamp.power.tick(EnergyNetwork.signal(level,pos));
            if (active) lamp.setChanged();
            if (active != state.getValue(LIT)) level.setBlock(pos,state.setValue(LIT,active),Block.UPDATE_ALL);
            EnergyNetwork.enqueue(level,pos,lamp);
        }
    }
}
