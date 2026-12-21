package ic2.port.energy;

import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.BlockEvent;
import dev.architectury.event.events.common.LifecycleEvent;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import java.util.*;
import java.util.stream.Collectors;
import ic2.port.EnergyNetwork;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

public final class EnergyContent {
    static final Map<String, RegistrySupplier<WireBlock>> WIRES = new LinkedHashMap<>();
    static RegistrySupplier<BlockEntityType<WireEntity>> wireType;
    static RegistrySupplier<Item> painter;
    static RegistrySupplier<BlockEntityType<PowerEntity>> powerType;
    private static final List<RegistrySupplier<Item>> ITEMS = new ArrayList<>();

    private static Identifier id(String key) { return Identifier.fromNamespaceAndPath("ic2", key); }

    private static BlockBehaviour.Properties block(String key) {
        return BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, id(key)))
                .pushReaction(PushReaction.IMMOVEABLE);
    }

    private static Item.Properties item(String key) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(key)));
    }

    public static List<Item> items() { return ITEMS.stream().map(RegistrySupplier::get).toList(); }

    public static void register() {
        StorageMenu.register();
        LifecycleEvent.SERVER_LEVEL_UNLOAD.register(EnergyNetwork::unload);
        LifecycleEvent.SERVER_STOPPED.register(EnergyNetwork::stopped);
        BlockEvent.BREAK.register((level, pos, state, player) -> {
            if (!(state.getBlock() instanceof WireBlock)
                    || !(level.getBlockEntity(pos) instanceof WireEntity wire) || !wire.isFoamed())
                return EventResult.pass();
            // The first break removes the casing only. The same conductor stays in the EU grid.
            if (!level.isClientSide() && player != null && !player.isSpectator() && player.isAlive()
                    && player.isWithinBlockInteractionRange(pos, 1) && level.mayInteract(player, pos))
                wire.stripFoam();
            return EventResult.interruptFalse();
        });
        var blocks = DeferredRegister.create("ic2", Registries.BLOCK);
        var items = DeferredRegister.create("ic2", Registries.ITEM);
        var types = DeferredRegister.create("ic2", Registries.BLOCK_ENTITY_TYPE);
        var units = new ArrayList<RegistrySupplier<PowerBlock>>();
        Cable.TYPES.forEach((name, cable) -> {
            var wire = blocks.register(name, () -> WireBlock.create(cable, block(name).noOcclusion().strength(.5f,5)));
            WIRES.put(name, wire);
            items.register(name, () -> new BlockItem(wire.get(), item(name).useBlockDescriptionPrefix()));
        });
        for (PowerUnit.Kind kind : PowerUnit.Kind.values()) {
            String name = kind.name().toLowerCase(Locale.ROOT);
            var unit = blocks.register(name, () -> new PowerBlock(kind, block(name).strength(2,10)));
            units.add(unit);
            items.register(name, () -> new PowerItem(unit.get(), item(name).useBlockDescriptionPrefix(),
                    StorageLayout.valueOf(kind.name())));
        }
        painter = items.register("painter", () -> new Item(item("painter").stacksTo(1)));
        for (Paint color : Paint.values()) {
            String name = "painter_" + color.id();
            items.register(name, () -> new PainterItem(item(name), color));
        }
        items.register("single_use_battery", () -> new EnergizedItem.Disposable(item("single_use_battery")));
        for (Battery battery : Battery.values()) {
            String name = battery.name().toLowerCase(Locale.ROOT);
            items.register(name, () -> new EnergizedItem(item(name), battery));
        }
        wireType = types.register("wire", () -> new BlockEntityType<>(WireEntity::new,
                WIRES.values().stream().map(s -> (Block)s.get()).collect(Collectors.toUnmodifiableSet())));
        powerType = types.register("power_unit", () -> new BlockEntityType<>(PowerEntity::new,
                units.stream().map(s -> (Block)s.get()).collect(Collectors.toUnmodifiableSet())));
        blocks.register();
        items.register();
        types.register();
        for (var entry : items) ITEMS.add(entry);
    }

    private EnergyContent() {}
}
