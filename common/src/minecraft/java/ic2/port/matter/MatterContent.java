package ic2.port.matter;

import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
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

public final class MatterContent {
    static RegistrySupplier<BlockEntityType<MatterEntity>> type;
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("ic2", name); }
    private static Item.Properties item(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name)));
    }

    public static void register() {
        MatterMenu.register();
        var blocks = DeferredRegister.create("ic2", Registries.BLOCK);
        var items = DeferredRegister.create("ic2", Registries.ITEM);
        var types = DeferredRegister.create("ic2", Registries.BLOCK_ENTITY_TYPE);
        for (String name : List.of("matter_generator", "scanner_machine", "pattern_storage", "replicator")) {
            var block = blocks.register(name, () -> new MatterBlock(name));
            items.register(name, () -> new BlockItem(block.get(), item(name).useBlockDescriptionPrefix()));
        }
        items.register("crystal_memory", () -> new Memory(item("crystal_memory").stacksTo(1)));
        type = types.register("matter", () -> {
            var all = new HashSet<Block>();
            for (var entry : blocks) all.add(entry.get());
            return new BlockEntityType<>(MatterEntity::new, all);
        });
        blocks.register();
        items.register();
        types.register();
    }

    static final class Memory extends Item {
        Memory(Properties properties) { super(properties); }
        static String read(ItemStack disk) {
            if (!(disk.getItem() instanceof Memory)) return "";
            String id = disk.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getStringOr("ic2Pattern", "");
            var key = Identifier.tryParse(id);
            return key != null && BuiltInRegistries.ITEM.getOptional(key).isPresent() ? id : "";
        }
        static void write(ItemStack disk, String pattern, double milliBuckets) {
            // Snapshot for display only. The server always prices new copies against its live recipe index.
            CustomData.update(DataComponents.CUSTOM_DATA, disk, tag -> {
                tag.putString("ic2Pattern", pattern);
                if (Double.isFinite(milliBuckets) && milliBuckets>=0) tag.putDouble("ic2PatternUu",milliBuckets);
                else tag.remove("ic2PatternUu");
            });
        }
        @Override public void appendHoverText(ItemStack stack, TooltipContext context,
                                             net.minecraft.world.item.component.TooltipDisplay display,
                                             java.util.function.Consumer<Component> lines,
                                             net.minecraft.world.item.TooltipFlag flag) {
            super.appendHoverText(stack,context,display,lines,flag);
            String pattern=read(stack);
            if (pattern.isEmpty()) {
                lines.accept(Component.translatable("ic2.description.memory.empty"));
                return;
            }
            var item=BuiltInRegistries.ITEM.getOptional(Identifier.parse(pattern)).orElseThrow();
            lines.accept(Component.translatable("ic2.description.memory.item").append(" ")
                    .append(item.getDefaultInstance().getHoverName()));
            double volume=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY)
                    .copyTag().getDoubleOr("ic2PatternUu",-1);
            String cost=MemoryReadout.volume(volume);
            if (!cost.isEmpty()) lines.accept(Component.translatable("ic2.description.memory.matter").append(" "+cost));
        }
    }

    static final class MatterBlock extends BaseEntityBlock {
        final String name;
        MatterBlock(String name) {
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
        @Override public MatterEntity newBlockEntity(BlockPos pos, BlockState state) {
            return type.get().create(pos, state);
        }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual) {
            return level.isClientSide() ? null : createTickerHelper(actual, type.get(), MatterEntity::tick);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                            Player player, BlockHitResult hit) {
            if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof MatterEntity entity) {
                if (player.isShiftKeyDown()) return InteractionResult.PASS;
                if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer)
                    dev.architectury.registry.menu.MenuRegistry.openExtendedMenu(serverPlayer,entity);
            }
            return InteractionResult.SUCCESS;
        }
        @Override protected boolean hasAnalogOutputSignal(BlockState state) {
            return name.equals(MatterLayout.GENERATOR);
        }
        @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
            return level.getBlockEntity(pos) instanceof MatterEntity entity ? entity.signal() : 0;
        }
        @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
            Containers.updateNeighboursAfterDestroy(state, level, pos);
        }
    }

    private MatterContent() {}
}
