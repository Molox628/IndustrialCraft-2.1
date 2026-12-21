package ic2.port.equipment;

import dev.architectury.registry.registries.DeferredRegister;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;

public final class EquipmentContent {
    static final String PLATE = "jetpack_attachment_plate";
    private static final Set<String> IDS = Arrays.stream(Gear.values()).map(Gear::id).collect(Collectors.toUnmodifiableSet());

    public static boolean ownsItem(String id) {
        String path = id.startsWith("ic2:") ? id.substring(4) : id;
        return PLATE.equals(path) || IDS.contains(path);
    }
    static Identifier id(String name) { return Identifier.fromNamespaceAndPath("ic2", name); }

    public static void register() {
        Controls.register();
        var items = DeferredRegister.create("ic2", Registries.ITEM);
        for (Gear gear : Gear.values()) {
            items.register(gear.id(), () -> {
                var props = new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(gear.id()))).stacksTo(1);
                switch (gear) {
                    case DIAMOND_DRILL, IRIDIUM_DRILL -> props.attributes(ToolAttack.DIAMOND.modifiers);
                    case DRILL, ELECTRIC_HOE, ELECTRIC_TREETAP, MINING_LASER, NANO_SABER ->
                            props.attributes(ToolAttack.IRON.modifiers);
                    default -> { }
                }
                if (gear == Gear.DRILL || gear == Gear.DIAMOND_DRILL || gear == Gear.IRIDIUM_DRILL)
                    return new MiningDrill(props, gear);
                if (gear.slot == Gear.Slot.HAND) return new ElectricTool(props, gear);
                return Wearables.create(props, gear);
            });
        }
        items.register(PLATE, () -> new Item(new Item.Properties()
                .setId(ResourceKey.create(Registries.ITEM, id(PLATE)))));
        items.register();
        SpecialRecipe.register();
    }

    private EquipmentContent() {}
}
