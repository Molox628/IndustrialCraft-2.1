package ic2.port.rotors;

import dev.architectury.registry.registries.DeferredRegister;
import ic2.api.item.ITerraformingBP;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

public final class WorldContent {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create("ic2", Registries.BLOCK);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create("ic2", Registries.ITEM);
    private static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create("ic2", Registries.BLOCK_ENTITY_TYPE);
    static Supplier<BlockEntityType<WorldMachine>> machine;
    static Supplier<Block> barrel, terra;
    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("ic2", path); }
    private static Item.Properties properties(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name)));
    }
    private static Supplier<Block> block(String name) {
        var block = BLOCKS.<Block>register(name, () -> new WorldBlock(BlockBehaviour.Properties.of()
                .setId(ResourceKey.create(Registries.BLOCK, id(name))).strength(2,name.equals("barrel") ? 6 : 10).pushReaction(PushReaction.IMMOVEABLE)));
        ITEMS.register(name, () -> name.equals("barrel")
                ? new BarrelItem(block.get(),properties(name).stacksTo(1).useBlockDescriptionPrefix())
                : new BlockItem(block.get(),properties(name).useBlockDescriptionPrefix()));
        return block;
    }
    public static void register() {
        barrel = block("barrel");
        terra = block("terraformer");
        machine = TYPES.register("world_machine", () -> new BlockEntityType<>(WorldMachine::new, Set.of(barrel.get(), terra.get())));
        for (Blueprint chip : Blueprint.values()) ITEMS.register(chip.id(), () -> new Chip(chip));
        for (int i = 0; i < Barrel.DRINKS.length; i++) {
            String name = "booze_mug_" + Barrel.DRINKS[i];
            int kind = i;
            ITEMS.register(name, () -> new Beverage(properties(name).stacksTo(1), kind));
        }
        Brewing.register();
        BLOCKS.register();
        ITEMS.register();
        TYPES.register();
    }
    static final class Chip extends Item implements ITerraformingBP {
        final Blueprint blueprint;
        Chip(Blueprint blueprint) {
            super(WorldContent.properties(blueprint.id()).stacksTo(1));
            this.blueprint = blueprint;
        }
        @Override public double getConsume(ItemStack stack) { return blueprint.cost; }
        @Override public int getRange(ItemStack stack) { return blueprint.range; }
        @Override public boolean canInsert(ItemStack stack, Player player, Level world, BlockPos pos) { return true; }
        @Override public boolean terraform(ItemStack stack, Level world, BlockPos pos) {
            return world instanceof ServerLevel server && new Terraforming(server,server.getRandom()).apply(blueprint,pos);
        }
    }
    private WorldContent() {}
}
