package ic2.port.config;

import java.util.Locale;
import java.util.Map;

/** Translate 1.12 OreDictionary entries into the shared tags used on both loaders. */
public final class OreNames {
    private OreNames() {}

    private static final Map<String,String> PREFIX = Map.of("ore","ores", "ingot","ingots", "dust","dusts",
            "block","storage_blocks", "gem","gems", "plate","plates", "nugget","nuggets", "raw","raw_materials", "dye","dyes");

    public static String commonTag(String key) {
        if (key.equals("circuitBasic")) return "c:circuits/basic";
        if (key.equals("circuitAdvanced")) return "c:circuits/advanced";
        if (key.equals("treeLeaves")) return "minecraft:leaves";
        if (key.equals("treeSapling")) return "minecraft:saplings";
        if (key.equals("stickWood")) return "c:rods/wooden";
        if (key.equals("logWood")) return "minecraft:logs";
        if (key.equals("plankWood")) return "minecraft:planks";
        for (var entry : PREFIX.entrySet()) {
            String head = entry.getKey();
            if (key.startsWith(head) && key.length() > head.length() && Character.isUpperCase(key.charAt(head.length())))
                return "c:" + entry.getValue() + "/" + snakeCase(key.substring(head.length()));
        }
        return "c:" + snakeCase(key);
    }

    private static String snakeCase(String key) {
        return key.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
    }
}
