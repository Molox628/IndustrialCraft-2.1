package ic2.port.reactor;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

class ReactorBlock extends Block {
    enum Role { CORE, CHAMBER, VESSEL, HATCH, REDSTONE, PORT, EXCHANGER, INJECTOR }

    final Role role;

    static ReactorBlock create(Role role, Properties properties) {
        return switch (role) {
            case CORE, PORT -> new Device(role, properties);
            case CHAMBER, HATCH -> new Access(role, properties);
            case EXCHANGER, INJECTOR -> new Device(role, properties) {
                @Override protected EnumProperty<Direction> facing() { return FACING; }
            };
            default -> new ReactorBlock(role, properties);
        };
    }

    protected EnumProperty<Direction> facing() { return HORIZONTAL_FACING; }

    ReactorBlock(Role role, Properties properties) {
        super(properties);
        this.role = role;
        registerDefaultState(defaultBlockState().setValue(facing(), Direction.NORTH).setValue(LIT, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(facing(), LIT);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction look=facing()==FACING ? context.getNearestLookingDirection() : context.getHorizontalDirection();
        return defaultBlockState().setValue(facing(),look.getOpposite());
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state, level, pos, old, moved);
        if (level instanceof ServerLevel server && !old.is(this)) ReactorEntity.structureChanged(server,pos,role);
        if (role == Role.CHAMBER && level instanceof ServerLevel server && !old.is(this))
            server.scheduleTick(pos, this, 1);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block source,
                                             Orientation orientation, boolean moved) {
        super.neighborChanged(state, level, pos, source, orientation, moved);
        if (role == Role.CHAMBER && level instanceof ServerLevel server && server.getBlockState(pos).is(this))
            server.scheduleTick(pos, this, 1);
    }

    @Override protected void tick(BlockState state, ServerLevel server, BlockPos pos, RandomSource random) {
        if (role != Role.CHAMBER || !server.getBlockState(pos).is(this)) return;
        // A missing chunk is not proof of detachment. Wait without forcing its load.
        boolean missingNeighbor = false;
        for (Direction direction : Direction.values()) {
            BlockPos neighbor = pos.relative(direction);
            if (!server.hasChunkAt(neighbor)) missingNeighbor = true;
            else if (server.getBlockState(neighbor).is(ReactorContent.core.get())) return;
        }
        if (missingNeighbor) server.scheduleTick(pos, this, 20);
        else server.destroyBlock(pos, true); // Vanilla owns the only drop. Chambers never own the core's inventory.
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(facing(), rotation.rotate(state.getValue(facing())));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(facing(), mirror.mirror(state.getValue(facing())));
    }

    private static final class Access extends ReactorBlock implements EntityBlock, net.minecraft.world.WorldlyContainerHolder {
        Access(Role role, Properties properties) { super(role,properties); }

        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return ReactorContent.accessType.get().create(pos,state);
        }

        @Override public net.minecraft.world.WorldlyContainer getContainer(BlockState state,
                net.minecraft.world.level.LevelAccessor level, BlockPos pos) {
            if (!(level instanceof ServerLevel server) || !server.hasChunkAt(pos)) return null;
            return server.getBlockEntity(pos) instanceof ReactorAccessEntity access ? access.inventory() : null;
        }
    }

    private static class Device extends ReactorBlock implements EntityBlock {
        Device(Role role, Properties properties) {
            super(role, properties);
        }

        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return switch (role) {
                case CORE -> ReactorContent.reactorType.get().create(pos, state);
                case EXCHANGER -> ReactorContent.exchangerType.get().create(pos, state);
                case INJECTOR -> ReactorContent.injectorType.get().create(pos, state);
                case PORT -> ReactorContent.portType.get().create(pos, state);
                default -> throw new IllegalStateException(role.name());
            };
        }

        // These devices derive from Block rather than BaseEntityBlock. A block event
        // must be accepted on the server before Minecraft broadcasts it to clients.
        @Override protected boolean triggerEvent(BlockState state, Level level, BlockPos pos, int id, int data) {
            var tile = level.getBlockEntity(pos);
            return tile != null && tile.triggerEvent(id, data);
        }

        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
                Level level, BlockState state, BlockEntityType<T> type) {
            if (level.isClientSide()) return null;
            return (world, pos, block, entity) -> {
                if (entity instanceof ReactorInventory inventory) inventory.serverTick();
            };
        }
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                                                   BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.getItem() instanceof BlockItem block && block.getBlock() instanceof ReactorBlock)
            return InteractionResult.PASS;
        if (role == Role.PORT && level.getBlockEntity(pos) instanceof ReactorPortEntity port)
            return port.useCell(stack, player, hand);
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                          Player player, BlockHitResult hit) {
        ReactorInventory owner = switch (role) {
            case CHAMBER -> ReactorEntity.attached(level, pos);
            case HATCH, REDSTONE -> ReactorEntity.enclosed(level, pos);
            default -> level.getBlockEntity(pos) instanceof ReactorInventory inventory ? inventory : null;
        };
        if (owner == null) return InteractionResult.PASS;
        if (!level.isClientSide()) {
            if (!player.isShiftKeyDown() && role != Role.REDSTONE) {
                if (owner instanceof dev.architectury.registry.menu.ExtendedMenuDataProvider<?> core && player instanceof net.minecraft.server.level.ServerPlayer server)
                    dev.architectury.registry.menu.MenuRegistry.openExtendedMenu(server, core);
                else player.openMenu(owner);
            }
            player.sendOverlayMessage(owner.status());
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return role == Role.CORE || role == Role.INJECTOR; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        if (level.getBlockEntity(pos) instanceof CoolantInjectorEntity injector) return injector.comparator();
        return level.getBlockEntity(pos) instanceof ReactorEntity reactor ? reactor.comparator() : 0;
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        ReactorEntity.structureChanged(level,pos,role);
        Containers.updateNeighboursAfterDestroy(state, level, pos);
    }
}
