package ic2.port.assets;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.regex.Pattern;

/** Convert the crafting and smelting tables of a verified 2.8.222 release to 26.4 data. */
public final class CraftingImport {
    private static final String BASE = "assets/ic2/config/";
    private static final Pattern ORE_BOUNDARY = Pattern.compile("([a-z0-9])([A-Z])");
    private static final Pattern LOCATION = Pattern.compile("[a-z0-9_]+");
    private static final List<String> INSULATION = List.of("", "insulated_", "double_insulated_", "triple_insulated_");

    // The subfolders and serializers belong to the port. Recipe grids and quantities come from the local file.
    private static final Set<String> REACTOR = Set.of(
            "reactor_vessel", "reactor_access_hatch", "reactor_fluid_port", "reactor_redstone_port",
            "nuclear_reactor", "liquid_heat_exchanger", "reactor_chamber", "heat_conductor",
            "rsh_condensator", "lzh_condensator", "heat_storage", "tri_heat_storage", "hex_heat_storage",
            "heat_exchanger", "reactor_heat_exchanger", "advanced_heat_exchanger", "component_heat_exchanger",
            "dual_mox_fuel_rod", "quad_mox_fuel_rod", "heat_plating", "neutron_reflector",
            "thick_neutron_reflector", "iridium_reflector", "dual_uranium_fuel_rod", "quad_uranium_fuel_rod",
            "heat_vent", "reactor_heat_vent", "advanced_heat_vent", "overclocked_heat_vent",
            "component_heat_vent", "plating", "containment_plating");
    private static final Set<String> PROGRESSION = Set.of(
            "upgrade_kit", "rubber_sheet", "resin_sheet", "wool_sheet", "wood_scaffold", "alloy_chestplate",
            "cf_pack", "jetpack", "carbon_boat", "rubber_boat", "electric_boat", "reinforced_door",
            "small_iron_dust", "dynamite_sticky", "remote", "wind_meter", "meter", "containment_box",
            "obscurator", "redstone_inverter_upgrade", "crowbar", "dynamite", "diamond", "iodine_tablet",
            "pump_lv_cover", "pump_mv_cover");
    private static final Set<String> CHARGED = Set.of(
            "upgrade_kit", "crop_harvester", "extractor", "pump", "mining_pipe", "advanced_batpack",
            "batpack", "energy_pack", "nano_boots", "nano_chestplate", "nano_helmet", "nano_leggings",
            "quantum_boots", "quantum_chestplate", "quantum_helmet", "quantum_leggings", "lapotron_crystal",
            "charging_re_battery", "advanced_charging_re_battery", "charging_energy_crystal",
            "charging_lapotron_crystal", "nano_saber", "nightvision_goggles", "scanner", "advanced_scanner",
            "diamond_drill", "iridium_drill", "mining_laser", "obscurator", "fluid_pulling_upgrade",
            "industrial_workbench", "batch_crafter", "electric_wrench", "electric_treetap");
    private static final Set<String> COMBINED = Set.of("uranium_block", "uranium_pellet", "mox_pellet", "rtg_pellet");
    private final Map<String, byte[]> files = new LinkedHashMap<>();
    private final Map<String, Integer> variants = new HashMap<>();

    private CraftingImport() {}

    public static Map<String, byte[]> convert(Map<String, byte[]> jar) throws IOException {
        CraftingImport importer = new CraftingImport();
        try {
            for (String table : List.of("shaped_recipes", "shapeless_recipes", "furnace")) {
                byte[] contents = jar.get(BASE + table + ".ini");
                if (contents == null) throw new IOException("Missing crafting table " + table);
                for (String raw : new String(contents, StandardCharsets.UTF_8).lines().toList()) {
                    String line = raw.strip();
                    if (line.isEmpty() || line.startsWith(";")) continue;
                    int split = line.indexOf(" = ");
                    if (split < 1) throw new IOException("Invalid crafting entry in " + table);
                    String left = line.substring(0, split);
                    String right = line.substring(split + 3);
                    if (table.equals("furnace")) importer.smelt(left, right);
                    else if (!left.contains("@filler")) importer.craft(left, right);
                }
            }
            // The actual match and result logic lives in the port's dynamic recipe serializers.
            for (String suffix : List.of("repair_rsh", "repair_lzh_lapis", "repair_lzh_redstone",
                    "dye_quantum", "attach_jetpack", "foreign_copper")) {
                importer.add("special/" + suffix, Map.of("type", "ic2:special/" + suffix));
            }
        } catch (IllegalArgumentException | IndexOutOfBoundsException malformed) {
            throw new IOException("Invalid crafting table", malformed);
        }
        if (importer.files.size() != 451) throw new IOException("Incomplete crafting tables");
        return importer.files;
    }

    private void smelt(String source, String result) throws IOException {
        String input = item(source);
        if (!input.startsWith("ic2:")) return;
        var data = new LinkedHashMap<String,Object>();
        data.put("type", "minecraft:smelting");
        data.put("ingredient", input);
        data.put("result", result(result));
        int xp = result.indexOf("@xp:");
        data.put("experience", xp < 0 ? 0.0 : Double.parseDouble(result.substring(xp + 4).strip()));
        data.put("cookingtime", 200);
        add("smelt_" + name(input), data);
    }

    private static String name(String id) throws IOException {
        String path = id.substring(id.indexOf(':') + 1);
        if (!LOCATION.matcher(path).matches()) throw new IOException("Invalid crafting identifier");
        return path;
    }

    private static Map<String,Object> result(String spec) {
        String[] output = spec.split("\\s+", 2)[0].split("\\*");
        var result = new LinkedHashMap<String,Object>();
        result.put("id", item(output[0]));
        result.put("count", output.length == 1 ? 1 : Integer.parseInt(output[1]));
        return result;
    }

    private void craft(String left, String right) throws IOException {
        var product = result(right);
        String id = (String) product.get("id");
        String name = name(id);
        // Vanilla covers copper storage. The port has a separate cross-mod copper serializer.
        if (id.equals("minecraft:copper_block") || id.equals("minecraft:copper_ingot")) return;
        // These inputs occur in every combination of literal and OreDictionary variants.
        // The all-tagged grid includes the literal inputs through the port's item tags.
        if (COMBINED.contains(name) && left.contains("ic2:nuclear#")) return;

        boolean shaped = left.startsWith("\"");
        boolean insulating = !shaped && name.endsWith("_cable") && left.contains("ic2:cable#");
        boolean cell = name.equals("water_cell") || name.equals("lava_cell");
        String suffix = shaped ? "shaped" : "shapeless";
        String type = "minecraft:crafting_" + suffix;
        if (CHARGED.contains(name)) type = shaped ? "ic2:charged" : "ic2:charged_shapeless";
        else if (left.contains("Fluid:")) type = "ic2:cell_" + suffix;
        else if (left.contains("OreDict:craftingTool")) type = "ic2:crafting_tool";
        var data = new LinkedHashMap<String,Object>();
        data.put("type", type);
        if (REACTOR.contains(name)) data.put("result", product);
        if (shaped) {
            shaped(name, left, data);
        } else {
            var ingredients = new ArrayList<Object>();
            for (String part : left.split("\\s+")) ingredients.add(ingredient(part));
            if (cell || insulating) Collections.rotate(ingredients, 1);
            if (cell) product.remove("count");
            data.put("ingredients", ingredients);
        }
        data.put("result", product);
        add(path(id, name, shaped, insulating, left), data);
    }

    private String path(String id, String name, boolean shaped, boolean insulating, String left) {
        if (name.equals("jetpack_attachment_plate")) return "special/" + name;
        if (name.equals("painter") && !shaped) return name + "_reset";
        if (name.equals("diamond")) return "progression/industrial_diamond_exchange";
        if (insulating) {
            int level = left.lastIndexOf("insulation:");
            char from = left.charAt(level + "insulation:".length());
            if (from != '0') return name + "_from_" + from;
        }
        int index = variants.merge(name, 1, Integer::sum);
        if (name.equals("small_iron_dust"))
            return "progression/" + name + "_hidden" + (index == 1 ? "" : "_reverse");
        if (PROGRESSION.contains(name))
            return "progression/" + name + (index == 1 ? "" : "_alternate");
        String prefix = REACTOR.contains(name) ? "reactor/" : id.startsWith("minecraft:") ? "vanilla_" : "";
        return prefix + name + (index == 1 ? "" : "_" + index);
    }

    private static void shaped(String name, String left, Map<String,Object> data) throws IOException {
        int end = left.indexOf('"', 1);
        var pattern = trim(left.substring(1, end));
        var slots = new LinkedHashMap<String,Object>();
        for (String entry : left.substring(end + 1).strip().split("\\s+")) {
            String[] pair = entry.split(":", 2);
            slots.put(pair[0], ingredient(pair[1]));
        }

        // Keep the symbol names and field order used by the 26.4 recipe identifiers.
        if (PROGRESSION.contains(name) || name.equals("jetpack_attachment_plate")) {
            boolean sequential = PROGRESSION.contains(name);
            Map<Character,Character> symbols = new LinkedHashMap<>();
            var renamed = new LinkedHashMap<String,Object>();
            for (int i = 0; i < pattern.size(); i++) {
                char[] row = pattern.get(i).toCharArray();
                for (int column = 0; column < row.length; column++) {
                    char original = row[column];
                    if (original == ' ') continue;
                    char to = sequential ? symbols.computeIfAbsent(original, k -> (char) ('A' + symbols.size()))
                            : (original == 'R' ? 'S' : original);
                    row[column] = to;
                    renamed.put(String.valueOf(to), slots.get(String.valueOf(original)));
                }
                pattern.set(i, new String(row));
            }
            slots = renamed;
        } else if (name.equals("painter")) {
            slots.putFirst("I", slots.get("I"));
        } else if (name.equals("advanced_re_battery") || name.equals("re_battery") || name.equals("detector_cable")) {
            slots.putFirst("C", slots.get("C"));
        }
        for (String row : pattern)
            for (char symbol : row.toCharArray())
                if (symbol != ' ' && slots.get(String.valueOf(symbol)) == null) throw new IOException("Unknown grid key");
        data.put("pattern", pattern);
        data.put("key", slots);
    }

    private static List<String> trim(String grid) throws IOException {
        var rows = new ArrayList<>(Arrays.asList(grid.split("\\|", -1)));
        while (!rows.isEmpty() && rows.getFirst().isBlank()) rows.removeFirst();
        while (!rows.isEmpty() && rows.getLast().isBlank()) rows.removeLast();
        if (rows.isEmpty() || rows.size() > 3) throw new IOException("Invalid recipe height");
        int left = 3, right = 0;
        for (String row : rows) {
            if (row.length() > 3) throw new IOException("Invalid recipe width");
            if (row.isBlank()) continue;
            left = Math.min(left, row.length() - row.stripLeading().length());
            right = Math.max(right, row.stripTrailing().length());
        }
        for (int i = 0; i < rows.size(); i++) rows.set(i, (rows.get(i) + "   ").substring(left, right));
        return rows;
    }

    private static Object ingredient(String token) {
        if (token.equals("ic2:tfbp@*")) return List.of("ic2:tfbp_blank", "ic2:tfbp_chilling", "ic2:tfbp_cultivation",
                "ic2:tfbp_desertification", "ic2:tfbp_flatification", "ic2:tfbp_irrigation", "ic2:tfbp_mushroom");
        if (token.equals("Fluid:water") || token.equals("Fluid:lava")) {
            String liquid = token.substring(6);
            return List.of("minecraft:" + liquid + "_bucket", "ic2:" + liquid + "_cell");
        }
        if (token.contains("|")) {
            if (token.startsWith("OreDict:dust"))
                return "#ic2:recipe_ore/blend_" + token.substring(12, token.indexOf('|')).toLowerCase(Locale.ROOT);
            var values = Arrays.stream(token.split("\\|")).map(CraftingImport::item).distinct().toList();
            return values.size() == 1 ? values.getFirst() : values;
        }
        return item(token);
    }

    private static String item(String token) {
        return switch (token) {
            case "Fluid:ic2coolant" -> "ic2:coolant_cell";
            case "OreDict:circuitAdvanced" -> "#ic2:recipe_circuits/advanced";
            case "OreDict:circuitBasic" -> "#ic2:recipe_circuits/basic";
            case "OreDict:gemDiamond" -> "#ic2:recipe_input/diamond";
            case "OreDict:logWood@*" -> "#minecraft:logs";
            case "OreDict:plankWood" -> "#minecraft:planks";
            case "OreDict:treeLeaves" -> "#ic2:recipe_input/leaves";
            case "OreDict:treeSapling" -> "#ic2:recipe_input/saplings";
            case "ic2:resource#copper_block" -> "minecraft:copper_block";
            case "ic2:resource#copper_ore" -> "minecraft:copper_ore";
            case "ic2:ingot#copper" -> "minecraft:copper_ingot";
            case "ic2:crafting#coal_block" -> "ic2:compressed_coal_ball";
            case "ic2:crafting#iridium" -> "ic2:iridium_plate";
            case "ic2:fluid_cell#ic2weed_ex" -> "ic2:weed_ex_cell";
            case "ic2:mining_pipe#pipe" -> "ic2:mining_pipe";
            case "ic2:mug#empty" -> "ic2:empty_mug";
            case "ic2:nuclear#mox" -> "ic2:mox_pellet";
            case "ic2:nuclear#small_plutonium" -> "ic2:tiny_plutonium";
            case "ic2:nuclear#small_uranium_235" -> "ic2:tiny_uranium_235";
            case "ic2:nuclear#uranium" -> "ic2:uranium_pellet";
            case "ic2:painter@*" -> "#ic2:painters";
            case "ic2:te#scanner" -> "ic2:scanner_machine";
            case "ic2:upgrade_kit#mfsu" -> "ic2:upgrade_kit";
            case "minecraft:brick_block@*" -> "minecraft:bricks";
            case "minecraft:carpet" -> "minecraft:white_carpet";
            case "minecraft:dirt@*" -> "#ic2:recipe_input/dirt";
            case "minecraft:dye@14" -> "minecraft:orange_dye";
            case "minecraft:dye@15" -> "minecraft:bone_meal";
            case "minecraft:dye@4" -> "minecraft:lapis_lazuli";
            case "minecraft:log@3" -> "minecraft:jungle_log";
            case "minecraft:reeds@*" -> "minecraft:sugar_cane";
            case "minecraft:sand@*" -> "#ic2:recipe_input/sand";
            case "minecraft:stone@*" -> "#ic2:recipe_input/stone";
            case "minecraft:tallgrass@*" -> "#ic2:recipe_input/short_grass";
            case "minecraft:trapdoor@*" -> "minecraft:oak_trapdoor";
            case "minecraft:wool@*" -> "#minecraft:wool";
            default -> flatten(token);
        };
    }

    private static String flatten(String token) {
        if (token.startsWith("OreDict:"))
            return "#ic2:recipe_ore/" + ORE_BOUNDARY.matcher(token.substring(8)).replaceAll("$1_$2").toLowerCase(Locale.ROOT);
        int variant = token.indexOf('#');
        if (variant < 0) return token.split("@", 2)[0];
        String family = token.substring(4, variant);
        String value = token.substring(variant + 1);
        return "ic2:" + switch (family) {
            case "cover", "sheet", "plate", "dust", "ingot", "casing", "boat", "upgrade",
                 "block_cutting_blade", "scaffold", "fence", "glass" -> value + "_" + family;
            case "tfbp", "painter", "crushed", "purified" -> family + "_" + value;
            case "fluid_cell" -> value + "_cell";
            case "cable" -> {
                String[] cable = value.substring(5).split(",insulation:");
                yield INSULATION.get(Integer.parseInt(cable[1])) + cable[0] + "_cable";
            }
            case "pipe" -> value.substring(5).replace(",size:", "_pipe_");
            default -> value;
        };
    }

    private void add(String path, Map<String,?> recipe) throws IOException {
        String key = "data/ic2/recipe/" + path + ".json";
        if (files.putIfAbsent(key, (json(recipe, 0) + "\n").getBytes(StandardCharsets.UTF_8)) != null)
            throw new IOException("Duplicate crafting recipe " + key);
    }

    // Canonical indentation and object order keep the imported pack reproducible without a JSON dependency.
    private static String json(Object value, int level) throws IOException {
        if (value instanceof Number number) return number.toString();
        if (value instanceof String text) {
            if (text.chars().anyMatch(c -> c < 32 || c == '"' || c == '\\')) throw new IOException("Invalid recipe text");
            return "\"" + text + "\"";
        }
        String indent = "\n" + "  ".repeat(level);
        String nested = indent + "  ";
        if (value instanceof Map<?, ?> map) {
            StringJoiner fields = new StringJoiner("," + nested, "{" + nested, indent + "}");
            for (var entry : map.entrySet())
                fields.add(json(entry.getKey(), level) + ": " + json(entry.getValue(), level + 1));
            return fields.toString();
        }
        if (value instanceof List<?> list) {
            StringJoiner elements = new StringJoiner("," + nested, "[" + nested, indent + "]");
            for (Object entry : list) elements.add(json(entry, level + 1));
            return elements.toString();
        }
        throw new IOException("Unsupported recipe data");
    }
}
