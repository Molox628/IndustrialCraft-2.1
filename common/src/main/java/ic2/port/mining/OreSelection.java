package ic2.port.mining;

import java.util.HashSet;
import java.util.List;
import ic2.port.config.OreNames;
import java.util.Map;
import java.util.Set;

/** The 1.12 IC2.ini list uses metadata, named IC2 variants and Forge OreDictionary keys.
 * Modern registries use separate IDs and common item/block tags. */
record OreSelection(Set<String> items, Set<String> tags) {
    private static final List<String> RESOURCES = List.of(
            "ic2:basalt", "minecraft:copper_ore", "ic2:lead_ore", "ic2:tin_ore", "ic2:uranium_ore",
            "ic2:bronze_block", "minecraft:copper_block", "ic2:lead_block", "ic2:steel_block",
            "ic2:tin_block", "ic2:uranium_block", "ic2:reinforced_stone", "ic2:machine",
            "ic2:advanced_machine", "ic2:reactor_vessel", "ic2:silver_block");
    private static final Map<String,List<String>> VARIANTS = Map.of(
            "ic2:resource", RESOURCES,
            "minecraft:stone", List.of("minecraft:stone", "minecraft:granite", "minecraft:polished_granite",
                    "minecraft:diorite", "minecraft:polished_diorite", "minecraft:andesite", "minecraft:polished_andesite"),
            "minecraft:log", List.of("minecraft:oak_log", "minecraft:spruce_log", "minecraft:birch_log", "minecraft:jungle_log"),
            "minecraft:log2", List.of("minecraft:acacia_log", "minecraft:dark_oak_log"),
            "minecraft:sand", List.of("minecraft:sand", "minecraft:red_sand"),
            "minecraft:dirt", List.of("minecraft:dirt", "minecraft:coarse_dirt", "minecraft:podzol"));
    static OreSelection parse(String value) {
        var items = new HashSet<String>();
        var tags = new HashSet<String>();
        for (String part : value.split(",")) {
            String entry = part.strip();
            if (entry.isEmpty()) continue;
            int at = entry.indexOf('@');
            String name = at < 0 ? entry : entry.substring(0, at);
            String meta = at < 0 ? "0" : entry.substring(at + 1);
            boolean any = meta.equals("*") || meta.equals("32767");
            if (name.startsWith("#")) {
                tags.add(name.substring(1));
            } else if (name.startsWith("OreDict:")) {
                tags.add(OreNames.commonTag(name.substring(8)));
            } else if (name.startsWith("ic2:resource#")) {
                String variant = name.substring(13);
                for (var id : RESOURCES) if (id.endsWith(":" + variant)) items.add(id);
            } else if (VARIANTS.containsKey(name)) {
                var ids = VARIANTS.get(name);
                if (any) items.addAll(ids);
                else {
                    int index;
                    try { index = Integer.parseInt(meta); }
                    catch (NumberFormatException ignored) { continue; }
                    if (index >= 0 && index < ids.size()) items.add(ids.get(index));
                }
            } else if (any || meta.equals("0")) {
                items.add(name);
            }
        }
        return new OreSelection(Set.copyOf(items), Set.copyOf(tags));
    }
}
