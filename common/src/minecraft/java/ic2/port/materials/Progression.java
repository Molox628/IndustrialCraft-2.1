package ic2.port.materials;

import dev.architectury.event.events.common.InteractionEvent;
import dev.architectury.registry.registries.DeferredRegister;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.*;
import ic2.port.equipment.ExperimentalArmor;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockSetType;

public final class Progression {
    static Identifier id(String name) { return Identifier.fromNamespaceAndPath("ic2", name); }
    private static Item.Properties item(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM,id(name)));
    }
    private static BlockBehaviour.Properties block(String name) {
        return BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK,id(name)));
    }
    private static ArmorMaterial material(String name,int durability,int protection,float toughness) {
        var armor = Map.of(ArmorType.CHESTPLATE, protection);
        return new ArmorMaterial(durability, armor, 12, SoundEvents.ARMOR_EQUIP_IRON, toughness, 0f,
                TagKey.create(Registries.ITEM, id("repairs_"+name)), ResourceKey.create(EquipmentAssets.ROOT_ID,id(name)));
    }
    public static void register() {
        var blocks = DeferredRegister.create("ic2",Registries.BLOCK);
        var items = DeferredRegister.create("ic2",Registries.ITEM);
        var effects = DeferredRegister.create("ic2",Registries.MOB_EFFECT);
        effects.register("radiation", Radiation::new);
        for (String name: List.of("redstone_inverter_upgrade","industrial_diamond","upgrade_kit"))
            items.register(name,()->new Item(item(name)));
        for (String name: List.of("pump_lv_cover","pump_mv_cover"))
            items.register(name,()->new ic2.port.transport.CoverItem(item(name)));
        for (String name:List.of("debug_item","filled_fuel_can","empty_fuel_can"))
            items.register(name,()->new Item(item(name).stacksTo(1)));
        for (String name:List.of("heavy_water_cell","hot_water_cell","creosote_cell","pahoehoe_lava_cell","milk_cell"))
            items.register(name,()->new Item(item(name)));
        items.register("crowbar",()->new ic2.port.transport.CoverItem(item("crowbar")
                .attributes(ic2.port.equipment.ToolAttack.HAND_TOOL.modifiers).durability(250)));
        items.register("meter",()->new Item(item("meter").stacksTo(1)));
        items.register("wind_meter",()->new Instruments.Electric(item("wind_meter")
                .attributes(ic2.port.equipment.ToolAttack.IRON.modifiers),true));
        items.register("obscurator",()->new Instruments.Electric(item("obscurator"),false));
        items.register("iodine_tablet",()->new Radiation.Tablet(item("iodine_tablet")));
        items.register("alloy_chestplate",()->new Item(item("alloy_chestplate")
                .humanoidArmor(material("alloy",50,9,2f),ArmorType.CHESTPLATE)));
        items.register("jetpack",()->new FluidPack(item("jetpack")
                .humanoidArmor(material("jetpack",1,0,0),ArmorType.CHESTPLATE)
                .attributes(ExperimentalArmor.modifiers(ArmorType.CHESTPLATE.getSlot())),true));
        items.register("cf_pack",()->new FluidPack(item("cf_pack")
                .humanoidArmor(material("batpack",1,0,0),ArmorType.CHESTPLATE)
                .attributes(ExperimentalArmor.modifiers(ArmorType.CHESTPLATE.getSlot())),false));
        for (String name : List.of("resin_sheet","rubber_sheet","wool_sheet","wood_scaffold","reinforced_wood_scaffold","reinforced_door")) {
            var holder = blocks.register(name, () -> switch (name) {
                case "wood_scaffold", "reinforced_wood_scaffold" -> new ScaffoldBlock(block(name),false,name.startsWith("reinforced_"));
                case "reinforced_door" -> new ReinforcedDoor(block(name).strength(50,90).requiresCorrectToolForDrops().noOcclusion());
                default -> new SheetBlock(block(name).noOcclusion(),name);
            });
            items.register(name, () -> name.equals("reinforced_door")
                    ? new DoubleHighBlockItem(holder.get(),item(name).useBlockDescriptionPrefix())
                    : new BlockItem(holder.get(),item(name).useBlockDescriptionPrefix()));
        }
        effects.register();
        blocks.register();
        items.register();
        Obscurator.register();
        InteractionEvent.RIGHT_CLICK_BLOCK.register(Instruments::click);
    }
    static final class ReinforcedDoor extends DoorBlock {
        ReinforcedDoor(Properties settings) { super(BlockSetType.IRON,settings); }
    }
    private Progression() {}
}
