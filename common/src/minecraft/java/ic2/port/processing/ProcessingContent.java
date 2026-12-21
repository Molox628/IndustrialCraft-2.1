package ic2.port.processing;

import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

public final class ProcessingContent {
    static RegistrySupplier<BlockEntityType<ProcessorEntity>> type;
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("ic2", name); }
    private static Item.Properties item(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name)));
    }

    public static void register() {
        var blocks = DeferredRegister.create("ic2", Registries.BLOCK);
        var items = DeferredRegister.create("ic2", Registries.ITEM);
        var types = DeferredRegister.create("ic2", Registries.BLOCK_ENTITY_TYPE);
        for (String name : List.of("induction_furnace", "solid_canner", "fluid_bottler")) {
            var block = blocks.register(name, () -> new ProcessingBlock(name));
            items.register(name, () -> new BlockItem(block.get(), item(name).useBlockDescriptionPrefix()));
        }
        type = types.register("processing", () -> {
            var all = new HashSet<Block>();
            for (var entry : blocks) all.add(entry.get());
            return new BlockEntityType<>(ProcessorEntity::new, all);
        });
        blocks.register();
        items.register();
        types.register();
    }

    static final class ProcessingBlock extends BaseEntityBlock {
        final String name;
        ProcessingBlock(String name) {
            super(Properties.of().setId(ResourceKey.create(Registries.BLOCK, id(name)))
                    .strength(2,10).pushReaction(PushReaction.IMMOVEABLE));
            this.name = name;
            registerDefaultState(defaultBlockState().setValue(HORIZONTAL_FACING, Direction.NORTH).setValue(LIT, false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
            builder.add(HORIZONTAL_FACING, LIT);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite());
        }
        @Override public ProcessorEntity newBlockEntity(BlockPos pos, BlockState state) {
            return type.get().create(pos, state);
        }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual) {
            return level.isClientSide() ? null : createTickerHelper(actual, type.get(), ProcessorEntity::tick);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                            Player player, BlockHitResult hit) {
            if (player.isShiftKeyDown()) return InteractionResult.PASS;
            if (player instanceof net.minecraft.server.level.ServerPlayer server
                    && level.getBlockEntity(pos) instanceof ProcessorEntity entity)
                dev.architectury.registry.menu.MenuRegistry.openExtendedMenu(server,entity);
            return InteractionResult.SUCCESS;
        }
        @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
        @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
            return level.getBlockEntity(pos) instanceof ProcessorEntity entity ? entity.comparator() : 0;
        }
        @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
            Containers.updateNeighboursAfterDestroy(state, level, pos);
        }
    }

    private ProcessingContent() {}
}
