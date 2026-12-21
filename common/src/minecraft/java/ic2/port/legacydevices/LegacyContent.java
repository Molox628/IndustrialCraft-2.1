package ic2.port.legacydevices;

import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import java.util.HashSet;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/** These three TE items are present in the Experimental tab without crafting recipes. */
public final class LegacyContent {
    enum Kind {
        FABRICATOR("mass_fabricator", "matter_generator"),
        BENCH("uu_assembly_bench", "replicator"),
        TERMINAL("trading_terminal", "");

        final String name;
        final String alternative;
        Kind(String name, String alternative) { this.name = name; this.alternative = alternative; }
    }

    static RegistrySupplier<BlockEntityType<LegacyEntity>> type;
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("ic2", name); }
    private static Item.Properties item(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name)));
    }

    public static void register() {
        TerminalMenu.register();
        var blocks = DeferredRegister.create("ic2", Registries.BLOCK);
        var items = DeferredRegister.create("ic2", Registries.ITEM);
        var types = DeferredRegister.create("ic2", Registries.BLOCK_ENTITY_TYPE);
        for (Kind kind : Kind.values()) {
            var block = blocks.register(kind.name, () -> new DeviceBlock(kind));
            items.register(kind.name, () -> new BlockItem(block.get(), item(kind.name).useBlockDescriptionPrefix()
                    .rarity(kind == Kind.FABRICATOR ? Rarity.RARE : Rarity.UNCOMMON)) {
                @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                                       Consumer<Component> lines, TooltipFlag flag) {
                    super.appendHoverText(stack, context, display, lines, flag);
                    if (!kind.alternative.isEmpty()) lines.accept(Component.translatable("tooltip.ic2.legacy.replacement",
                            Component.translatable("block.ic2." + kind.alternative)));
                    if (kind == Kind.BENCH) lines.accept(Component.translatable("gui.ic2.matter.stencil"));
                }
            });
        }
        items.register("matter", () -> new Item(item("matter").rarity(Rarity.RARE)));
        items.register("water_sheet", () -> new Sheet("water_sheet", Blocks.WATER));
        items.register("lava_sheet", () -> new Sheet("lava_sheet", Blocks.LAVA));
        items.register("remote_interface_upgrade", () -> new Item(item("remote_interface_upgrade")));
        type = types.register("legacy_devices", () -> {
            var devices = new HashSet<Block>();
            for (var block : blocks) devices.add(block.get());
            return new BlockEntityType<>(LegacyEntity::new, devices);
        });
        blocks.register();
        items.register();
        types.register();
    }

    private static final class Sheet extends Item {
        private final Block fluid;
        Sheet(String name, Block fluid) { super(item(name)); this.fluid = fluid; }

        @Override public InteractionResult useOn(UseOnContext context) {
            Player player = context.getPlayer();
            if (player == null) return InteractionResult.PASS;
            Level level = context.getLevel();
            BlockPos pos = context.getClickedPos();
            if (!level.getBlockState(pos).canBeReplaced()) pos = pos.relative(context.getClickedFace());
            if (!level.isInWorldBounds(pos) || !level.getBlockState(pos).canBeReplaced()
                    || !level.mayInteract(player, pos) || !player.mayUseItemAt(pos, context.getClickedFace(), context.getItemInHand()))
                return InteractionResult.FAIL;
            if (!level.isClientSide()) {
                if (!level.setBlockAndUpdate(pos, fluid.defaultBlockState())) return InteractionResult.FAIL;
                level.playSound(null, pos, fluid == Blocks.WATER ? SoundEvents.BUCKET_EMPTY : SoundEvents.BUCKET_EMPTY_LAVA,
                        SoundSource.BLOCKS, 1, 1);
                context.getItemInHand().consume(1, player);
            }
            return InteractionResult.SUCCESS;
        }
    }

    static final class DeviceBlock extends BaseEntityBlock {
        final Kind kind;
        DeviceBlock(Kind kind) {
            super(Properties.of().setId(ResourceKey.create(Registries.BLOCK, id(kind.name)))
                    .strength(2, 10).pushReaction(PushReaction.IMMOVEABLE));
            this.kind = kind;
            registerDefaultState(defaultBlockState().setValue(HORIZONTAL_FACING, Direction.NORTH).setValue(LIT, false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(HORIZONTAL_FACING, LIT);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite());
        }
        @Override public LegacyEntity newBlockEntity(BlockPos pos, BlockState state) { return type.get().create(pos, state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual) {
            return level.isClientSide() || kind == Kind.TERMINAL ? null : createTickerHelper(actual, type.get(), LegacyEntity::tick);
        }
        @Override protected boolean hasAnalogOutputSignal(BlockState state) { return kind != Kind.TERMINAL; }
        @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
            return level.getBlockEntity(pos) instanceof LegacyEntity device ? device.signal() : 0;
        }
        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                            Player player, BlockHitResult hit) {
            if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof LegacyEntity device) {
                if (kind == Kind.TERMINAL) {
                    if (player instanceof net.minecraft.server.level.ServerPlayer server) TerminalMenu.open(server,device);
                } else if (player.isShiftKeyDown()) return InteractionResult.PASS;
                else if (player instanceof net.minecraft.server.level.ServerPlayer server)
                    dev.architectury.registry.menu.MenuRegistry.openExtendedMenu(server,device);
            }
            return InteractionResult.SUCCESS;
        }
        @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
            Containers.updateNeighboursAfterDestroy(state, level, pos);
        }
    }

    private LegacyContent() {}
}
