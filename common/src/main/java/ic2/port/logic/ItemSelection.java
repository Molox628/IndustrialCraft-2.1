package ic2.port.logic;

import ic2.port.config.OreNames;
import ic2.port.transport.LegacyVariant;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BiPredicate;

/** ConfigUtil item lists. Resolve old numeric families and post-flattening item names together. */
final class ItemSelection {
    private final Set<String> tags = new HashSet<>();
    private final Set<String> variants = new HashSet<>();
    private final Set<String> families = new HashSet<>();

    ItemSelection(String list) {
        for (String token : list.split(",")) {
            String value = token.strip().replace("IC2:", "ic2:");
            if (value.isEmpty()) continue;
            if (value.startsWith("OreDict:")) {
                tags.add(OreNames.commonTag(value.substring(8)));
            } else if (value.startsWith("#")) {
                tags.add(value.substring(1));
            } else {
                int split = value.indexOf('@');
                String id = split < 0 ? value : value.substring(0,split);
                String meta = split < 0 ? "0" : value.substring(split+1);
                if (meta.equals("*") || meta.equals("32767")) families.add(id);
                else variants.add(id + "@" + meta);
            }
        }
    }

    boolean matches(String item, BiPredicate<String,String> hasTag) {
        var legacy = switch (item) {
            case "minecraft:snow" -> new LegacyVariant("minecraft:snow_layer",0,"");
            case "minecraft:snow_block" -> new LegacyVariant("minecraft:snow",0,"");
            default -> LegacyVariant.of(item,0);
        };
        return matches(item,legacy.family(),legacy.meta(),hasTag);
    }

    boolean matches(String item, String old, int meta, BiPredicate<String,String> hasTag) {
        if (families.contains(old) || variants.contains(old+"@"+meta)) return true;
        // Also accept a flattened identifier or a named IC2 variant in a modern config.
        if (!item.isEmpty()) {
            if (!item.equals("minecraft:snow") && !item.equals(old)
                    && (families.contains(item) || variants.contains(item+"@0"))) return true;
            if (old.startsWith("ic2:")) {
                String name = item.substring(item.indexOf(':')+1);
                if (variants.contains(old+"#"+name+"@0")) return true;
                // Named material variants use the metal, not the whole flattened path.
                String suffix = "_" + old.substring(4);
                if (name.endsWith(suffix) &&
                        variants.contains(old+"#"+name.substring(0,name.length()-suffix.length())+"@0")) return true;
            }
            for (String tag : tags) if (hasTag.test(item,tag)) return true;
        }
        return false;
    }
}
