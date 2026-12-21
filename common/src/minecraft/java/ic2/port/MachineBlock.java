package ic2.port;

import dev.architectury.registry.menu.MenuRegistry;
import net.minecraft.server.level.ServerPlayer;
import ic2.port.config.ExperimentalConfig;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

class MachineBlock extends BaseEntityBlock {
    final String name;

    // Block builds its state definition from its superclass constructor, before name is assigned.
    static MachineBlock create(String name, Properties properties) {
        return name.equals("batbox") || name.equals("electric_heat_generator") ? new MachineBlock(name,properties) {
            @Override protected EnumProperty<Direction> facing() { return FACING; }
        } : new MachineBlock(name,properties);
    }

    protected EnumProperty<Direction> facing() { return HORIZONTAL_FACING; }

    private MachineBlock(String name, Properties properties) {
        super(properties);
        this.name = name;
        registerDefaultState(defaultBlockState().setValue(facing(), Direction.NORTH).setValue(LIT, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(facing(), LIT);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(facing(), (facing() == FACING ? context.getNearestLookingDirection() : context.getHorizontalDirection()).getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(facing(), rotation.rotate(state.getValue(facing())));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(facing(), mirror.mirror(state.getValue(facing())));
    }

    @Override public MachineEntity newBlockEntity(BlockPos pos, BlockState state) {
        return IndustrialContent.machines.get().create(pos, state);
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, IndustrialContent.machines.get(), MachineEntity::tick);
    }

    @Override protected boolean isSignalSource(BlockState state) { return "batbox".equals(name); }
    @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return isSignalSource(state) && state.getValue(LIT) ? 15 : 0;
    }

    @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder context) {
        var drops = super.getDrops(state, context);
        if (name.equals("batbox") && context.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof MachineEntity entity) {
            double fraction = Math.clamp(ExperimentalConfig.number("balance/energyRetainedInStorageBlockDrops", .8), 0, 1);
            int eu = (int)(entity.storedEu() * fraction);
            if (eu > 0) for (var stack : drops) if (stack.is(asItem()) && stack.getCount() == 1) {
                CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt("ic2StoredEu", eu));
                break;
            }
        }
        return drops;
    }
    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (name.equals("batbox") && !level.isClientSide() && level.getBlockEntity(pos) instanceof MachineEntity entity) {
            int eu = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getIntOr("ic2StoredEu", 0);
            if (eu > 0 && eu <= entity.machine.capacity() && entity.machine.energy() == 0) {
                entity.machine.insertEu(eu);
                entity.setChanged();
            }
        }
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) {
        return switch (name) {
            case "generator","electric_heat_generator","iron_furnace","blast_furnace" -> false;
            default -> true;
        };
    }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return hasAnalogOutputSignal(state) && level.getBlockEntity(pos) instanceof MachineEntity entity
                ? entity.machine.comparatorLevel() : 0;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                          Player player, BlockHitResult hit) {
        if (player.isShiftKeyDown()) return InteractionResult.PASS;
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof MachineEntity machine) {
            if (player instanceof ServerPlayer serverPlayer) MenuRegistry.openExtendedMenu(serverPlayer, machine);
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        Containers.updateNeighboursAfterDestroy(state, level, pos);
    }
}
