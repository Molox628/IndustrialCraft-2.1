package ic2.port.steam;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

class SteamBlock extends Block implements EntityBlock {
    final SteamMachine.Type type;
    static SteamBlock create(SteamMachine.Type type,Properties properties) {
        return switch (type) {
            case FLUID_HEAT_GENERATOR, STEAM_KINETIC_GENERATOR, FERMENTER -> new SteamBlock(type,properties) {
                @Override EnumProperty<Direction> facing() { return FACING; }
            };
            default -> new SteamBlock(type,properties);
        };
    }
    EnumProperty<Direction> facing() { return HORIZONTAL_FACING; }

    private SteamBlock(SteamMachine.Type type, Properties properties) {
        super(properties);
        this.type = type;
        registerDefaultState(defaultBlockState().setValue(facing(), Direction.NORTH).setValue(LIT, false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(facing(), LIT);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(facing(), (facing()==FACING ? context.getNearestLookingDirection() : context.getHorizontalDirection()).getOpposite());
    }
    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(facing(), rotation.rotate(state.getValue(facing())));
    }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(facing(), mirror.mirror(state.getValue(facing())));
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return SteamContent.machine.get().create(pos, state);
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) return null;
        return (world, pos, block, entity) -> { if (entity instanceof SteamEntity steam) steam.tick(); };
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof SteamEntity steam) {
            if (!player.isShiftKeyDown()) ic2.port.generation.GeneratorMenu.open(player,steam);
        }
        return InteractionResult.SUCCESS;
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        Containers.updateNeighboursAfterDestroy(state, level, pos);
    }
}
