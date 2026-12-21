package ic2.port.mining;

import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import ic2.port.energy.StorageSlots;
import ic2.port.equipment.MiningLaser;
import java.util.List;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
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
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

public final class MiningContent {
    static LaserProtection protection = (level, player, pos, state, tile) -> false;
    static RegistrySupplier<BlockEntityType<MiningEntity>> type;
    static RegistrySupplier<Block> pipe;
    static RegistrySupplier<EntityType<LaserProjectile>> laser;

    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("ic2", name); }
    private static BlockBehaviour.Properties props(String name) {
        return BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, id(name)))
                .strength(name.equals("mining_pipe") ? 6 : 2,name.equals("mining_pipe") ? 6 : 10).pushReaction(PushReaction.IMMOVEABLE);
    }
    private static Item.Properties item(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name))).useBlockDescriptionPrefix();
    }

    public static void register() {
        var blocks = DeferredRegister.create("ic2", Registries.BLOCK);
        var items = DeferredRegister.create("ic2", Registries.ITEM);
        var types = DeferredRegister.create("ic2", Registries.BLOCK_ENTITY_TYPE);
        var entities = DeferredRegister.create("ic2", Registries.ENTITY_TYPE);
        laser = entities.register("mining_laser", () -> EntityType.Builder
                .<LaserProjectile>of(LaserProjectile::new, MobCategory.MISC)
                .sized(.8f, .8f).clientTrackingRange(10).updateInterval(5).noSave().noSummon()
                .build(ResourceKey.create(Registries.ENTITY_TYPE, id("mining_laser"))));
        var machines = new ArrayList<RegistrySupplier<MiningBlock>>();
        for (Mining.Machine kind : Mining.Machine.values()) {
            String name = kind.name().toLowerCase(Locale.ROOT);
            var block = blocks.register(name, () -> new MiningBlock(kind, props(name)));
            items.register(name, () -> new BlockItem(block.get(), item(name)));
            machines.add(block);
        }
        pipe = blocks.register("mining_pipe", () -> new Pipe(props("mining_pipe").noOcclusion()));
        items.register("mining_pipe", () -> new BlockItem(pipe.get(), item("mining_pipe")));
        type = types.register("mining", () -> new BlockEntityType<>(MiningEntity::new,
                machines.stream().map(s -> (Block)s.get()).collect(Collectors.toUnmodifiableSet())));
        blocks.register();
        items.register();
        types.register();
        entities.register();
        MiningLaser.registerTargeting();
        MiningMenu.register();
    }

    private static final class Pipe extends Block {
        Pipe(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(TIP, false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
            builder.add(TIP);
        }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return state.getValue(TIP) ? box(0, 0, 0, 16, 16, 16) : column(4, 0, 16);
        }
    }

    static final class MiningBlock extends BaseEntityBlock {
        final Mining.Machine kind;
        MiningBlock(Mining.Machine kind, Properties properties) {
            super(properties);
            this.kind = kind;
            registerDefaultState(defaultBlockState().setValue(FACING, kind == Mining.Machine.PUMP ?
                    Direction.DOWN : Direction.NORTH).setValue(LIT, false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING, LIT);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return kind == Mining.Machine.PUMP ? defaultBlockState() :
                    defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
        }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return type.get().create(pos, state);
        }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            return level.isClientSide() ? null : createTickerHelper(type, MiningContent.type.get(), MiningEntity::tick);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                               Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer server && !player.isSpectator()
                    && level.getBlockEntity(pos) instanceof MiningEntity machine && machine.stillValid(player))
                MenuRegistry.openExtendedMenu(server, machine);
            return InteractionResult.SUCCESS;
        }
        @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder context) {
            var drops = super.getDrops(state, context);
            if (kind == Mining.Machine.ADVANCED_MINER
                    && context.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof MiningEntity machine)
                StorageSlots.retain(drops, this, machine.energy());
            return drops;
        }
        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
            super.setPlacedBy(level, pos, state, placer, stack);
            if (kind == Mining.Machine.ADVANCED_MINER && level instanceof ServerLevel
                    && level.getBlockEntity(pos) instanceof MiningEntity machine && machine.energy() == 0) {
                int amount = StorageSlots.retained(stack, kind.capacity);
                if (amount > 0 && machine.demandedEu() >= amount) machine.insertEu(amount);
            }
        }
        @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
            Containers.updateNeighboursAfterDestroy(state, level, pos);
        }
    }

    private MiningContent() {}
}
