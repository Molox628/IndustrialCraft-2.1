package ic2.port.automation;

import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import java.util.ArrayList;
import java.util.Locale;
import java.util.stream.Collectors;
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
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

public final class AutomationContent {
    static RegistrySupplier<BlockEntityType<AutomationEntity>> type;

    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("ic2", name); }
    private static BlockBehaviour.Properties props(String name) {
        return BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, id(name)))
                .strength(2,10).pushReaction(PushReaction.IMMOVEABLE);
    }
    private static Item.Properties item(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name))).useBlockDescriptionPrefix();
    }

    /** Distributor and regulator output faces may not be used to fill their tanks. */
    public static boolean acceptsFluid(ic2.api.transport.FluidPort port, Direction input) {
        return !(port instanceof AutomationEntity tile) || tile.acceptsFluid(input);
    }

    public static boolean usesPhysicalFace(net.minecraft.world.WorldlyContainer container) {
        return container instanceof AutomationEntity;
    }

    public static void register() {
        AutomationMenu.register();
        var blocks = DeferredRegister.create("ic2", Registries.BLOCK);
        var items = DeferredRegister.create("ic2", Registries.ITEM);
        var types = DeferredRegister.create("ic2", Registries.BLOCK_ENTITY_TYPE);
        var machines = new ArrayList<RegistrySupplier<AutomationBlock>>();
        for (Automation kind : Automation.values()) {
            String name = kind.name().toLowerCase(Locale.ROOT);
            var block = blocks.register(name, () -> new AutomationBlock(kind, props(name)));
            items.register(name, () -> new BlockItem(block.get(), item(name)));
            machines.add(block);
        }
        type = types.register("automation", () -> new BlockEntityType<>(AutomationEntity::new,
                machines.stream().map(s -> (Block)s.get()).collect(Collectors.toUnmodifiableSet())));
        blocks.register();
        items.register();
        types.register();
    }

    static final class AutomationBlock extends BaseEntityBlock {
        final Automation kind;
        AutomationBlock(Automation kind, Properties properties) {
            super(properties);
            this.kind = kind;
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(LIT, false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING, LIT);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(FACING, context.getNearestLookingDirection().getOpposite());
        }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return type.get().create(pos, state);
        }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            return level.isClientSide() ? null : createTickerHelper(type, AutomationContent.type.get(), AutomationEntity::tick);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                               Player player, BlockHitResult hit) {
            if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof AutomationEntity machine)
                AutomationMenu.open(player,machine,false);
            return InteractionResult.SUCCESS;
        }
        @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
        @Override protected int getAnalogOutputSignal(BlockState state,Level level,BlockPos pos,Direction side) {
            return level.getBlockEntity(pos) instanceof AutomationEntity machine ? machine.signal() : 0;
        }
        @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
            Containers.updateNeighboursAfterDestroy(state, level, pos);
        }
    }

    private AutomationContent() {}
}
