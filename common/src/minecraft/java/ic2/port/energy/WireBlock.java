package ic2.port.energy;

import ic2.port.EnergyNetwork;
import ic2.port.audio.AudioContent;
import java.util.EnumMap;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

class WireBlock extends PipeBlock implements EntityBlock {
    private static final EnumProperty<DyeColor> COLOR = EnumProperty.create("color", DyeColor.class);

    static WireBlock create(Cable cable, Properties props) {
        return cable.paintable() ? new Paintable(cable, props) : new WireBlock(cable, props);
    }

    /** Bare metal, splitter and detector have no colour property, even in commands. */
    private static final class Paintable extends WireBlock {
        private final EnumMap<DyeColor, Cable> colors = new EnumMap<>(DyeColor.class);

        Paintable(Cable cable, Properties props) {
            super(cable, props);
            for (Paint color : Paint.values()) colors.put(DyeColor.valueOf(color.name()), cable.recolor(color));
            registerDefaultState(defaultBlockState().setValue(COLOR, DyeColor.BLACK));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(COLOR);
        }

        @Override Cable cable(BlockState state) { return colors.get(state.getValue(COLOR)); }
    }

    final Cable cable;

    private WireBlock(Cable cable, Properties props) {
        super(cable.material().thickness + cable.insulation() * 2, props.dynamicShape());
        this.cable = cable;
        BlockState state = defaultBlockState().setValue(LIT, false);
        for (var side : PROPERTY_BY_DIRECTION.values()) state = state.setValue(side, false);
        registerDefaultState(state);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DOWN, UP, NORTH, SOUTH, EAST, WEST, LIT);
    }

    Cable cable(BlockState state) { return cable; }

    private static boolean connects(Cable current, LevelReader level, BlockPos at, Direction side, BlockState state) {
        if (state.getBlock() instanceof WireBlock wire)
            return current.color().connects(wire.cable(state).color());
        if (BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(CHAMBER)) return true;
        if (!state.hasBlockEntity()) return false;
        var target = level.getBlockEntity(at);
        if (target == null || target.isRemoved()) return false;
        if (target instanceof PowerEntity) return true;
        return EnergyNetwork.connects(target, side.getOpposite(), current.color());
    }

    private static final Identifier CHAMBER = Identifier.parse("ic2:reactor_chamber");
    private static final Identifier CUTTER = Identifier.parse("ic2:cutter");
    private static final Identifier RUBBER = Identifier.parse("ic2:rubber");

    static BlockState connections(Level level, BlockPos pos, BlockState state, Cable cable) {
        for (var entry : PROPERTY_BY_DIRECTION.entrySet()) {
            var at = pos.relative(entry.getKey());
            if (level.isLoaded(at))
                state = state.setValue(entry.getValue(), connects(cable, level, at, entry.getKey(), level.getBlockState(at)));
        }
        return state;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return connections(context.getLevel(), context.getClickedPos(), defaultBlockState(), cable);
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state,
                                      net.minecraft.world.entity.LivingEntity placer, ItemStack item) {
        super.setPlacedBy(level,pos,state,placer,item);
        if (!level.isClientSide() && placer instanceof Player player && player.getMainHandItem() == item
                && player.getOffhandItem().getItem() instanceof PainterItem painter && state == level.getBlockState(pos))
            painter.paintPlacedCable(level,pos,player,this,state);
    }

    BlockState painted(Level level, BlockPos pos, BlockState state, Paint color) {
        Cable current = cable(state);
        if (!current.paintable() || current.color() == color) return state;
        BlockState next = state.setValue(COLOR, DyeColor.valueOf(color.name()));
        return connections(level, pos, next, cable(next));
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos neighbor, BlockState neighborState, RandomSource random) {
        if (level instanceof Level world && (world.isClientSide() || !world.isLoaded(neighbor))) return state;
        return state.setValue(PROPERTY_BY_DIRECTION.get(side), connects(cable(state), level, neighbor, side, neighborState));
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return EnergyContent.wireType.get().create(pos, state);
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                          BlockEntityType<T> type) {
        if (level.isClientSide() || type != EnergyContent.wireType.get()) return null;
        return (world, pos, current, entity) -> ((WireEntity)entity).tick(world, pos, current);
    }

    @Override protected boolean isSignalSource(BlockState state) {
        return cable.material() == Cable.Material.DETECTOR;
    }
    @Override protected int getSignal(BlockState state, BlockGetter world, BlockPos pos, Direction side) {
        return isSignalSource(state) && state.getValue(LIT) ? 15 : 0;
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return isSignalSource(state); }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level.getBlockEntity(pos) instanceof WireEntity wire ? wire.signal() : 0;
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return level.getBlockEntity(pos) instanceof WireEntity wire && wire.isFoamed()
                ? Shapes.block() : super.getShape(state, level, pos, context);
    }

    @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return level.getBlockEntity(pos) instanceof WireEntity wire && wire.hardened()
                ? Shapes.block() : super.getShape(state, level, pos, context);
    }

    @Override protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof WireEntity wire && wire.isFoamed()
                ? wire.casing().getDestroyProgress(player, level, pos) : super.getDestroyProgress(state, player, level, pos);
    }

    @Override protected InteractionResult useItemOn(ItemStack requested, BlockState state, Level level,
            BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        ItemStack item = player.getItemInHand(hand);
        if (!ItemStack.isSameItemSameComponents(requested, item)
                || !permitted(level, pos, player, item, hit.getDirection())) return InteractionResult.PASS;
        if (level.getBlockEntity(pos) instanceof WireEntity wire) {
            boolean sand = item.is(Blocks.SAND.asItem()) || item.is(Blocks.RED_SAND.asItem());
            boolean spray = !wire.isFoamed() && item.is(wire.casing().getBlock().asItem());
            if (spray || sand && wire.isFoamed() && !wire.hardened()) {
                if (!level.isClientSide()) {
                    if (!(spray ? wire.foam() : wire.harden())) return InteractionResult.FAIL;
                    item.consume(1, player);
                }
                return InteractionResult.SUCCESS;
            }
        }
        if (cable.insulation() < cable.material().maxInsulation && item.is(BuiltInRegistries.ITEM.getValue(CUTTER))) {
            var inventory = player.getInventory();
            var rubber = new ItemStack(BuiltInRegistries.ITEM.getValue(RUBBER));
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                var stack = inventory.getItem(i);
                if (!ItemStack.isSameItemSameComponents(stack, rubber)) continue;
                if (!level.isClientSide()) {
                    if (!replace(level, pos, state, cable.insulation() + 1)) return InteractionResult.FAIL;
                    stack.consume(1, player);
                    item.hurtAndBreak(1, player, hand);
                }
                return InteractionResult.SUCCESS;
            }
        }
        return super.useItemOn(item, state, level, pos, player, hand, hit);
    }

    private static boolean permitted(Level level, BlockPos pos, Player player, ItemStack item, Direction face) {
        return player.isAlive() && !player.isSpectator() && player.level() == level
                && player.isWithinBlockInteractionRange(pos, 1) && level.mayInteract(player, pos)
                && player.mayUseItemAt(pos, face, item);
    }

    @Override protected void attack(BlockState state, Level level, BlockPos pos, Player player) {
        if (level.isClientSide() || cable.insulation() == 0) return;
        for (InteractionHand hand : InteractionHand.values()) {
            var tool = player.getItemInHand(hand);
            if (!tool.is(BuiltInRegistries.ITEM.getValue(CUTTER)) || !permitted(level, pos, player, tool, Direction.UP))
                continue;
            if (!replace(level, pos, state, cable.insulation() - 1)) return;
            tool.hurtAndBreak(3, player, hand);
            Block.popResource(level, pos, new ItemStack(BuiltInRegistries.ITEM.getValue(RUBBER)));
            AudioContent.play(level, pos, "Tools/InsulationCutters.ogg");
            return;
        }
    }

    boolean replace(Level level, BlockPos pos, BlockState state, int layers) {
        if (level.getBlockState(pos) != state) return false;
        Cable next = cable(state).withInsulation(layers);
        BlockState replacement = EnergyContent.WIRES.get(next.id()).get().defaultBlockState();
        if (next.paintable()) replacement = replacement.setValue(COLOR, DyeColor.valueOf(next.color().name()));
        if (!(level.getBlockEntity(pos) instanceof WireEntity old)) return false;
        if (!level.setBlock(pos, connections(level, pos, replacement, next), Block.UPDATE_ALL)) return false;
        if (level.getBlockEntity(pos) instanceof WireEntity wire) wire.copyFoam(old);
        return true;
    }
}
