package ic2.port.generation;

import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import java.util.HashSet;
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
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

public final class GeneratorContent {
    static RegistrySupplier<BlockEntityType<GeneratorEntity>> type;
    static Identifier id(String name) { return Identifier.fromNamespaceAndPath("ic2",name); }

    public static void register() {
        GeneratorMenu.register();
        var blocks = DeferredRegister.create("ic2",Registries.BLOCK);
        var items = DeferredRegister.create("ic2",Registries.ITEM);
        var tiles = DeferredRegister.create("ic2",Registries.BLOCK_ENTITY_TYPE);
        for (var kind : Generation.values()) {
            var block = blocks.register(kind.id(), () -> new GeneratorBlock(kind));
            items.register(kind.id(), () -> new BlockItem(block.get(),new Item.Properties()
                    .setId(ResourceKey.create(Registries.ITEM,id(kind.id()))).useBlockDescriptionPrefix()));
        }
        items.register("ashes", () -> new Item(new Item.Properties().setId(ResourceKey.create(Registries.ITEM,id("ashes")))));
        type = tiles.register("generator", () -> {
            var all = new HashSet<Block>();
            for(var entry : blocks) all.add(entry.get());
            return new BlockEntityType<>(GeneratorEntity::new, all);
        });
        blocks.register();
        items.register();
        tiles.register();
    }

    static final class GeneratorBlock extends BaseEntityBlock {
        final Generation kind;
        GeneratorBlock(Generation kind) {
            super(Properties.of().setId(ResourceKey.create(Registries.BLOCK,id(kind.id())))
                    .strength(kind==Generation.CREATIVE_GENERATOR ? -1 : kind==Generation.MANUAL_KINETIC_GENERATOR ? 5 : 2,
                            kind==Generation.CREATIVE_GENERATOR ? 3600000 : 10).pushReaction(PushReaction.IMMOVEABLE));
            this.kind = kind;
            registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(LIT,false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
            builder.add(FACING,LIT);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(FACING,context.getNearestLookingDirection().getOpposite());
        }
        @Override public GeneratorEntity newBlockEntity(BlockPos pos, BlockState state) {
            return type.get().create(pos,state);
        }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> actual) {
            return level.isClientSide() ? null : createTickerHelper(actual,type.get(),GeneratorEntity::tick);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit) {
            if (!level.isClientSide() && level.getBlockEntity(pos) instanceof GeneratorEntity unit) {
                if (player.isShiftKeyDown()) level.setBlock(pos,state.cycle(FACING),UPDATE_ALL);
                else if (kind == Generation.MANUAL_KINETIC_GENERATOR) unit.turn(player);
                else if (kind != Generation.CREATIVE_GENERATOR) GeneratorMenu.open(player,unit);
                else player.sendOverlayMessage(unit.status());
            }
            return InteractionResult.SUCCESS;
        }
        @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
            Containers.updateNeighboursAfterDestroy(state,level,pos);
        }
    }
    private GeneratorContent() {}
}
