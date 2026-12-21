package ic2.port.steam;

import dev.architectury.registry.registries.DeferredRegister;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

public final class SteamContent {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create("ic2", Registries.BLOCK);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create("ic2", Registries.ITEM);
    private static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create("ic2", Registries.BLOCK_ENTITY_TYPE);
    static Supplier<BlockEntityType<SteamEntity>> machine;
    static Supplier<Item> turbine;

    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("ic2", name); }
    private static Item.Properties item(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name)));
    }

    public static boolean isTurbine(net.minecraft.world.level.block.entity.BlockEntity entity) {
        return entity instanceof SteamEntity steam && steam.isTurbine();
    }

    public static void register() {
        List<Supplier<? extends Block>> blocks = new ArrayList<>();
        for (var type : SteamMachine.Type.values()) {
            String name = type.id();
            var block = BLOCKS.register(name, () -> SteamBlock.create(type, BlockBehaviour.Properties.of()
                    .setId(ResourceKey.create(Registries.BLOCK, id(name)))
                    .strength(2,10).pushReaction(PushReaction.IMMOVEABLE)));
            blocks.add(block);
            ITEMS.register(name, () -> new BlockItem(block.get(), item(name).useBlockDescriptionPrefix()));
        }
        machine = TYPES.register("steam_machine", () -> {
            Set<Block> valid = blocks.stream().map(Supplier::get).collect(Collectors.toSet());
            return new BlockEntityType<>(SteamEntity::new, valid);
        });
        turbine = ITEMS.register("steam_turbine", () -> new Item(item("steam_turbine").durability(SteamMachine.turbineLife())));
        List<String> parts = List.of("copper_boiler", "steam_turbine_blade", "distilled_water_cell", "steam_cell",
                "superheated_steam_cell", "biomass_cell", "biogas_cell");
        for (String part : parts) ITEMS.register(part, () -> new Item(item(part)));
        BLOCKS.register();
        ITEMS.register();
        TYPES.register();
    }
    private SteamContent() {}
}
