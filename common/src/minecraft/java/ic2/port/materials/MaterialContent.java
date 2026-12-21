package ic2.port.materials;

import dev.architectury.event.events.common.InteractionEvent;
import dev.architectury.registry.registries.DeferredRegister;
import ic2.port.worldgen.IndustrialOre;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;

public final class MaterialContent {
    private static final List<String> METALS = List.of("tin", "lead", "uranium");
    private static final List<String> BLOCKS = List.of("tin_ore", "lead_ore", "uranium_ore",
            "machine", "advanced_machine", "bronze_block", "tin_block", "lead_block",
            "silver_block", "steel_block", "uranium_block", "luminator_flat", "reinforced_glass",
            "iron_scaffold", "reinforced_iron_scaffold", "foam", "reinforced_foam", "reinforced_stone", "wall");

    static final class CraftingTool extends Item implements ic2.port.equipment.NoVanillaRepair {
        CraftingTool(Properties properties) { super(properties); }
    }

    static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath("ic2", name);
    }

    private static Item.Properties properties(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name)));
    }

    /** OreDictionary inputs are optional, notably silver, which IC2 itself does not generate. */
    public static String recipeKey(ItemStack stack, String key) {
        if (key.startsWith("ic2:") || key.startsWith("minecraft:")) return key;
        return stack.typeHolder().tags().map(TagKey::location).filter(tag -> tag.getNamespace().equals("c"))
                .map(Identifier::getPath).map(MaterialContent::dictionaryInput)
                .filter(java.util.Objects::nonNull).sorted().findFirst().orElse(key);
    }

    private static String dictionaryInput(String tag) {
        int slash = tag.indexOf('/');
        if (slash <= 0) return null;
        String metal = tag.substring(slash + 1);
        if (!METALS.contains(metal) && !List.of("bronze","silver","steel","iron","gold","copper").contains(metal)) return null;
        String ns = switch (metal) {
            case "gold", "iron", "copper" -> "minecraft:";
            default -> "ic2:";
        };
        return switch (tag.substring(0, slash)) {
            case "ores", "raw_materials" -> ns + metal + "_ore";
            case "ingots" -> ns + metal + "_ingot";
            case "storage_blocks" -> ns + metal + "_block";
            case "dusts" -> "ic2:" + metal + "_dust";
            case "plates" -> "ic2:" + metal + "_plate";
            case "crushed_ores" -> "ic2:crushed_" + metal;
            case "purified_ores" -> "ic2:purified_" + metal;
            default -> null;
        };
    }

    public static void register() {
        var blocks = DeferredRegister.create("ic2", Registries.BLOCK);
        var items = DeferredRegister.create("ic2", Registries.ITEM);
        var types = DeferredRegister.create("ic2", Registries.BLOCK_ENTITY_TYPE);
        var serializers = DeferredRegister.create("ic2", Registries.RECIPE_SERIALIZER);
        serializers.register("charged", () -> ChargedRecipe.SERIALIZER);
        serializers.register("charged_shapeless", () -> ChargedRecipe.SHAPELESS);
        serializers.register("crafting_tool", () -> ToolRecipe.SERIALIZER);
        for (String name : BLOCKS) {
            var block = blocks.register(name, () -> {
                boolean ore = name.endsWith("_ore");
                var settings = BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, id(name)));
                if (name.equals("foam") || name.equals("reinforced_foam")) return new Foam(settings, name.equals("reinforced_foam"));
                if (name.equals("reinforced_glass")) return new Block(settings.noOcclusion().strength(5, 108).sound(BlockSoundSets.GLASS));
                if (name.equals("reinforced_stone")) return new Block(settings.requiresCorrectToolForDrops().strength(80, 180));
                if (name.endsWith("iron_scaffold")) return new ScaffoldBlock(settings,true,name.startsWith("reinforced_"));
                if (name.equals("wall")) return new ConstructionWall(settings);
                if (name.equals("luminator_flat")) return new LuminatorBlock(settings);
                return new Block(settings
                        .requiresCorrectToolForDrops().strength(switch (name) {
                            case "tin_ore" -> 3;
                            case "lead_ore" -> 2;
                            case "uranium_ore", "lead_block", "tin_block", "silver_block" -> 4;
                            case "advanced_machine", "steel_block" -> 8;
                            case "uranium_block" -> 6;
                            default -> 5;
                        },switch(name) {
                            case "tin_ore" -> 5;
                            case "lead_ore" -> 4;
                            case "uranium_ore" -> 6;
                            default -> 10;
                        })
                        .sound(ore ? BlockSoundSets.STONE : BlockSoundSets.METAL));
            });
            if (name.equals("wall")) {
                var printed = blocks.register("printed_wall", () -> new ConstructionWall.Printed(
                        BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, id("printed_wall")))
                                .overrideDescription(block.get().getDescriptionId()).overrideLootTable(block.get().getLootTable())));
                WallEntity.type = types.register(name, () -> new net.minecraft.world.level.block.entity.BlockEntityType<>(
                        WallEntity::new, java.util.Set.of(printed.get())));
            }
            if (name.equals("luminator_flat")) {
                LuminatorBlock.type = types.register(name, () -> new net.minecraft.world.level.block.entity.BlockEntityType<>(
                        LuminatorBlock.Lamp::new, java.util.Set.of(block.get())));
            }
            items.register(name, () -> name.equals("wall")
                    ? new ConstructionWall.WallItem(block.get(), properties(name).useBlockDescriptionPrefix())
                    : new BlockItem(block.get(), properties(name).useBlockDescriptionPrefix()));
        }
        items.register("empty_mug", () -> new Item(properties("empty_mug").stacksTo(1)));
        items.register("cold_coffee", () -> new CoffeeItem(properties("cold_coffee"), 1));
        items.register("dark_coffee", () -> new CoffeeItem(properties("dark_coffee"), 5));
        items.register("coffee", () -> new CoffeeItem(properties("coffee"), 6));
        items.register("scrap_box", () -> new ScrapBoxItem(properties("scrap_box")));
        items.register("foam_sprayer", () -> new Foam.Sprayer(properties("foam_sprayer")));
        items.register("forge_hammer", () -> new CraftingTool(properties("forge_hammer").durability(80)));
        items.register("cutter", () -> new CraftingTool(properties("cutter").durability(60)));
        items.register("wrench", () -> new WrenchItem(properties("wrench")));
        items.register("wrench_new", () -> new WrenchItem(properties("wrench_new")
                .attributes(ic2.port.equipment.ToolAttack.HAND_TOOL.modifiers)));
        InteractionEvent.RIGHT_CLICK_BLOCK.register(WrenchItem::click);
        WrenchItem.registerTargeting();
        bronze(items);
        hazmat(items);
        blocks.register();
        items.register();
        types.register();
        serializers.register();
        IndustrialOre.register();
        ic2.port.worldgen.ChestLoot.register();
    }

    private static void bronze(DeferredRegister<Item> items) {
        var repair = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "ingots/bronze"));
        var bronze = new ToolMaterial(BlockTags.INCORRECT_FOR_IRON_TOOL, 350, 6, 2, 13, repair);
        var mining = new ToolMaterial(BlockTags.INCORRECT_FOR_IRON_TOOL, 350, 5, 2, 13, repair);
        items.register("bronze_axe", () -> new Item(properties("bronze_axe").axe(mining, 6, -3.1f)));
        items.register("bronze_pickaxe", () -> new Item(properties("bronze_pickaxe").pickaxe(mining, 1, -2.8f)));
        items.register("bronze_hoe", () -> new Item(properties("bronze_hoe").hoe(bronze, -2, -1)));
        items.register("bronze_shovel", () -> new Item(properties("bronze_shovel").shovel(mining, 1.5f, -3)));
        items.register("bronze_sword", () -> new Item(properties("bronze_sword").sword(bronze, 3, -2.4f)));
        var protection = Map.of(ArmorType.BOOTS, 2, ArmorType.LEGGINGS, 5, ArmorType.CHESTPLATE, 6, ArmorType.HELMET, 2);
        var material = new ArmorMaterial(15, protection, 9, SoundEvents.ARMOR_EQUIP_IRON, 0, 0, repair,
                ResourceKey.create(EquipmentAssets.ROOT_ID, id("bronze")));
        for (var type : List.of(ArmorType.BOOTS, ArmorType.LEGGINGS, ArmorType.CHESTPLATE, ArmorType.HELMET)) {
            String name = "bronze_" + type.getSerializedName();
            items.register(name, () -> new Item(properties(name).humanoidArmor(material, type)));
        }
    }

    private static void hazmat(DeferredRegister<Item> items) {
        var protection = Map.of(ArmorType.BOOTS, 1, ArmorType.LEGGINGS, 1, ArmorType.CHESTPLATE, 1, ArmorType.HELMET, 1);
        var material = new ArmorMaterial(1, protection, 1, SoundEvents.ARMOR_EQUIP_LEATHER, 0, 0,
                TagKey.create(Registries.ITEM, id("repairs_hazmat")), ResourceKey.create(EquipmentAssets.ROOT_ID, id("hazmat")));
        for (var type : List.of(ArmorType.BOOTS, ArmorType.LEGGINGS, ArmorType.CHESTPLATE, ArmorType.HELMET)) {
            String name = type == ArmorType.BOOTS ? "rubber_boots" : "hazmat_" + type.getSerializedName();
            items.register(name, () -> new ic2.port.equipment.Hazmat(properties(name), material, type));
        }
    }

    private MaterialContent() {}
}
