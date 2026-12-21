package ic2.port.devices;

import ic2.port.equipment.Controls;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** A magnetizer works against the side of an unbranched iron pole. No vanilla bars or remote players. */
final class MagnetFence extends CrossCollisionBlock {
    private record Contacts(long time,Set<Long> touched) {}
    private static final WeakHashMap<ServerPlayer,Contacts> CONTACTS=new WeakHashMap<>();

    MagnetFence(Properties properties) {
        // BlockIC2Fence uses a quarter-block column, one block high for
        // selection and one and a half blocks high for entity collisions.
        super(4, 16, 4, 16, 24, properties);
        registerDefaultState(defaultBlockState().setValue(NORTH, false).setValue(EAST, false)
                .setValue(SOUTH, false).setValue(WEST, false).setValue(WATERLOGGED, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, EAST, SOUTH, WEST, WATERLOGGED);
    }

    private boolean fence(BlockState neighbor) {
        return neighbor.is(this) || neighbor.getBlock() instanceof FenceBlock || neighbor.is(BlockTags.FENCES);
    }

    private static boolean facingMagnetizer(BlockState state, Direction side) {
        return state.getBlock() instanceof DeviceContent.DeviceBlock device
                && DeviceLayout.MAGNETIZER.equals(device.name) && state.getValue(HORIZONTAL_FACING) == side.getOpposite();
    }

    private BlockState connections(BlockState state, LevelReader level, BlockPos pos) {
        // A horizontal fence takes precedence over every magnetizer on the same level.
        // Recompute the whole cross when a single neighbour changes.
        int fences = 0, magnets = 0;
        for (var side : Direction.Plane.HORIZONTAL) {
            var neighbor = pos.relative(side);
            if (level instanceof Level world && !world.isLoaded(neighbor)) continue;
            var next = level.getBlockState(neighbor);
            if (fence(next)) fences |= 1 << side.ordinal();
            else if (facingMagnetizer(next, side)) magnets |= 1 << side.ordinal();
        }
        int connections = fences != 0 ? fences : magnets;
        for (var side : Direction.Plane.HORIZONTAL)
            state = state.setValue(PROPERTY_BY_DIRECTION.get(side), (connections & (1 << side.ordinal())) != 0);
        return state;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        boolean water = context.getClickedFluidState().is(Fluids.WATER);
        return connections(defaultBlockState().setValue(WATERLOGGED, water), context.getLevel(), context.getClickedPos());
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
                                                BlockPos pos, Direction side, BlockPos neighborPos,
                                                BlockState neighborState, RandomSource random) {
        if (state.getValue(WATERLOGGED)) ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return side.getAxis().isHorizontal() ? connections(state, level, pos) : state;
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return box(state.getValue(WEST) ? 0 : 6, 0, state.getValue(NORTH) ? 0 : 6,
                state.getValue(EAST) ? 16 : 10, 16, state.getValue(SOUTH) ? 16 : 10);
    }

    private List<DeviceEntity> sources(Level level,BlockPos pos) {
        if (!level.isLoaded(pos) || !level.getBlockState(pos).is(this)) return null;
        var result=new ArrayList<DeviceEntity>();
        for (var side : Direction.Plane.HORIZONTAL) {
            BlockPos neighbor=pos.relative(side);
            if (!level.isLoaded(neighbor)) continue;
            BlockState state=level.getBlockState(neighbor);
            if (fence(state)) return null;
            if (facingMagnetizer(state, side) && level.getBlockEntity(neighbor) instanceof DeviceEntity device
                    && device.canBoost()) result.add(device);
        }
        return result;
    }

    @Override protected void entityInside(BlockState state,Level level,BlockPos pos,Entity entity,
                                          InsideBlockEffectApplier effects,boolean movement) {
        if (!(entity instanceof ServerPlayer player) || player.isSpectator() || !player.isAlive()) return;
        long time=level.getGameTime();
        // The same movement can be observed more than once per tick. Process each contacted block once.
        var contacts=CONTACTS.get(player);
        if (contacts==null || contacts.time()!=time) {
            contacts=new Contacts(time,new HashSet<>());
            CONTACTS.put(player,contacts);
        }
        if (!contacts.touched().add(pos.asLong())) return;
        player.resetFallDistance();
        var sources=MagneticPole.nearest(offset -> sources(level,pos.above(offset)));
        if (sources.isEmpty()) return;
        for (int i=0; i<sources.size(); i++)
            sources.get(i).boost(MagneticPole.cost(i,sources.size(),time));
        if (player.isShiftKeyDown()) return;
        var boots=player.getItemBySlot(EquipmentSlot.FEET);
        boolean metal=MagneticPole.metal(BuiltInRegistries.ITEM.getKey(boots.getItem()).toString());
        var motion=player.getDeltaMovement();
        player.setDeltaMovement(motion.x,MagneticPole.accelerate(motion.y,metal,Controls.alt(player),false),motion.z);
        player.connection.send(new ClientboundSetEntityMotionPacket(player));
    }
}
