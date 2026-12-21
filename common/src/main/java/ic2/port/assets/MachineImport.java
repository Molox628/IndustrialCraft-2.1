package ic2.port.assets;

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

import static java.nio.charset.StandardCharsets.UTF_8;

/** Translate the already verified 2.8.222 distribution. No class is defined or executed. */
public final class MachineImport {
    private static final String MC = "minecraft:";
    private static final String[] COLORS = ("white orange magenta light_blue yellow lime pink gray "
            + "light_gray cyan purple blue brown green red black").split(" ");
    private static final List<String> TREES = List.of("oak", "spruce", "birch", "jungle",
            "acacia", "dark_oak", "cherry", "pale_oak");
    private static final Pattern AMOUNT = Pattern.compile("\\*(\\d+)$");
    private static final Pattern ASSEMBLY = Pattern.compile(
            "\"([U ]{3}\\|[U ]{3}\\|[U ]{3})\" U:ic2:misc_resource#matter = (\\S+)");
    private static final Pattern LIMIT = Pattern.compile("@(?:heat|hardness|fluid):(\\d+)");
    private final Map<String, byte[]> jar;
    private final Map<String, String> names = new HashMap<>();
    private final Map<String, String> sortKeys = new HashMap<>();
    private final Map<String, List<String>> recipes = new TreeMap<>();

    public static Map<String, byte[]> convert(Map<String, byte[]> jar) throws IOException {
        try {
            MachineImport importer = new MachineImport(jar);
            return Map.of("ic2/machine-recipes.tsv", importer.machines(),
                    "ic2/legacy-assembly.tsv", importer.assembly(),
                    "ic2/uu-scan.tsv", importer.scan(),
                    "ic2/scrapbox.tsv", importer.drops());
        } catch (IllegalArgumentException | IndexOutOfBoundsException ex) {
            throw new IOException("Invalid IC2 machine registration", ex);
        }
    }

    private MachineImport(Map<String, byte[]> jar) throws IOException {
        this.jar = jar;
        // Old item or field name, flattened ID, optional numeric variant for registry ordering.
        try (var input = MachineImport.class.getResourceAsStream("/ic2/machine-ids.tsv")) {
            if (input == null) throw new IOException("Missing machine ID mappings");
            for (String row : new String(input.readAllBytes(), UTF_8).lines().toList()) {
                String[] part = row.split("\t");
                if (part.length < 2 || part.length > 3 || names.put(part[0], part[1]) != null)
                    throw new IOException("Malformed or duplicate machine ID mapping");
                if (part.length == 3) sortKeys.put(part[0], part[2]);
            }
        }
    }

    private byte[] require(String path) throws IOException {
        byte[] data = jar.get(path);
        if (data == null) throw new IOException("Missing IC2 entry " + path);
        return data;
    }

    private List<String> config(String name) throws IOException {
        return new String(require("assets/ic2/config/" + name + ".ini"), UTF_8).lines()
                .map(String::strip).filter(s -> !s.isEmpty() && !s.startsWith(";")).toList();
    }

    private String id(String key) {
        return names.getOrDefault(key, key);
    }

    private String order(String key) {
        if (key.startsWith("OreDict:")) return "ore:" + key.substring(8);
        return sortKeys.getOrDefault(key, key.contains("@") ? key.replace("@*", "@32767") : key + "@0");
    }

    private record Stack(String key, int count) {
        static Stack parse(String spec) {
            var m = AMOUNT.matcher(spec);
            return m.find() ? new Stack(spec.substring(0, m.start()), Integer.parseInt(m.group(1)))
                    : new Stack(spec, 1);
        }
    }

    private byte[] assembly() throws IOException {
        var data = new StringBuilder();
        for (String line : config("uu_recipes")) {
            var m = ASSEMBLY.matcher(line);
            if (!m.matches()) throw new IOException("Bad assembly pattern");
            var output = Stack.parse(m.group(2));
            data.append(m.group(1).replace("|", "").replace(' ', '.')).append('\t')
                    .append(id(output.key)).append('\t').append(output.count).append('\n');
        }
        return table(data, 41, "assembly");
    }

    private byte[] scan() throws IOException {
        var data = new StringBuilder();
        for (String line : config("uu_scan_values")) {
            String[] pair = line.split(" = ", 2);
            data.append(id(pair[0])).append('\t').append(pair[1]).append('\n');
        }
        return table(data, 129, "scan");
    }

    private static byte[] table(StringBuilder data, int count, String name) throws IOException {
        if (data.toString().lines().count() != count) throw new IOException("Incomplete IC2 " + name + " table");
        return data.toString().getBytes(UTF_8);
    }

    private byte[] machines() throws IOException {
        for (String name : List.of("blast_furnace", "block_cutter", "block_cutter_late", "thermal_centrifuge",
                "compressor", "furnace", "extractor", "macerator", "metal_former_cutting",
                "metal_former_extruding", "metal_former_rolling", "ore_washer")) {
            String machine = switch (name) {
                case "block_cutter_late" -> "block_cutter";
                case "thermal_centrifuge" -> "centrifuge";
                case "furnace" -> "electric_furnace";
                case "ore_washer" -> "ore_washing_plant";
                default -> name;
            };
            for (String line : config(name)) {
                String[] parts = line.split(" = ", 2);
                Stack source = Stack.parse(parts[0].split(" ")[0]);
                List<String> outputs = new ArrayList<>();
                int requirement = 0;
                for (String token : parts[1].split("\\s+")) {
                    var limit = LIMIT.matcher(token);
                    if (limit.matches()) requirement = Integer.parseInt(limit.group(1));
                    else if (!token.startsWith("@")) {
                        Stack out = Stack.parse(token);
                        outputs.add(id(out.key) + "*" + out.count);
                    }
                }
                register(machine, source, null, String.join("+", outputs), requirement);
            }
        }
        vanilla();
        canner();
        if (recipes.size() != 355) throw new IOException("Unexpected IC2 recipe registry size " + recipes.size());
        var data = new StringBuilder("line\tmachine\tmode\tinput\tsecondary\toutputs\trequirement\n");
        int line = 2;
        for (var rows : recipes.values()) {
            for (String row : rows) data.append(line).append('\t').append(row).append('\n');
            line++;
        }
        return table(data, 420, "machine");
    }

    private void register(String group, Stack input, Stack container, String output, int cost) throws IOException {
        int mode = switch (group) {
            case "metal_former_rolling" -> 1;
            case "metal_former_cutting" -> 2;
            default -> 0;
        };
        String machine = group.startsWith("metal_former_") ? "metal_former" : group;
        String key = group + "\t";
        String secondary = "";
        if (container != null) {
            key += order(container.key) + "*" + container.count + "+";
            secondary = id(container.key) + "*" + container.count;
        }
        // Registry order is lexicographic on the old input IDs. Aliases share a line number.
        key += order(input.key) + "*" + input.count;
        List<String> rows = new ArrayList<>();
        for (String alias : variants(input.key)) {
            rows.add(machine + "\t" + mode + "\t" + alias + "*" + input.count + "\t"
                    + secondary + "\t" + output + "\t" + cost);
        }
        if (recipes.put(key, rows) != null) throw new IOException("Duplicate recipe " + key);
    }

    private List<String> variants(String key) {
        var all = new ArrayList<String>();
        switch (key) {
            case "Fluid:water" -> all.addAll(List.of("ic2:water_cell", MC + "water_bucket"));
            case "minecraft:wool@*" -> {
                for (String color : COLORS) all.add(MC + color + "_wool");
            }
            case "minecraft:log@*", "minecraft:log2@*" -> {
                boolean second = key.contains("log2");
                for (String tree : TREES.subList(second ? 4 : 0, second ? 6 : 4)) all.add(MC + tree + "_log");
            }
            case "OreDict:plankWood", "OreDict:treeLeaves", "OreDict:treeSapling" -> {
                String type = key.endsWith("Wood") ? "planks" : key.endsWith("Leaves") ? "leaves" : "sapling";
                if (!type.equals("planks")) all.add("ic2:rubber_" + type);
                for (String tree : TREES) all.add(MC + tree + "_" + type);
            }
            default -> {
                String item = id(key).replace("@*", "");
                all.add(item);
                if (key.equals("OreDict:gemDiamond")) all.add("ic2:industrial_diamond");
                if (key.equals("minecraft:sand@*")) all.add(MC + "red_sand");
                if (item.startsWith(MC) && item.endsWith("_ore") && !item.equals(MC + "nether_quartz_ore")) {
                    String ore = item.substring(MC.length(), item.length() - 4);
                    all.add(MC + "deepslate_" + ore + "_ore");
                    if (List.of("iron", "gold", "copper").contains(ore)) all.add(MC + "raw_" + ore);
                }
            }
        }
        return all;
    }

    // Minecraft's 1.12 smelting categories were available alongside the mod's furnace.ini.
    private void vanilla() throws IOException {
        for (String food : List.of("beef", "chicken", "mutton", "porkchop", "rabbit")) smelt(food, "cooked_" + food);
        for (String ore : List.of("coal", "diamond", "emerald", "redstone")) smelt(ore + "_ore", ore);
        for (String material : List.of("iron", "golden", "chainmail")) {
            String nugget = material.equals("golden") ? "gold_nugget" : "iron_nugget";
            for (String armor : List.of("boots", "chestplate", "helmet", "leggings")) smelt(material + "_" + armor, nugget);
            if (material.equals("chainmail")) continue;
            for (String tool : List.of("axe", "hoe", "horse_armor", "pickaxe", "shovel", "sword"))
                smelt(material + "_" + tool, nugget);
        }
        for (int i = 0; i < COLORS.length; i++)
            smelt(COLORS[i] + "_terracotta", COLORS[i] + "_glazed_terracotta", "stained_hardened_clay@" + i);
        smelt("cod", "cooked_cod", "fish@0");
        smelt("salmon", "cooked_salmon", "fish@1");
        smelt("stone_bricks", "cracked_stone_bricks", "stonebrick@0");
        smelt("wet_sponge", "sponge", "sponge@1");
        smelt("cactus", "green_dye");
        smelt("chorus_fruit", "popped_chorus_fruit");
        smelt("clay", "terracotta");
        smelt("clay_ball", "brick");
        smelt("cobblestone", "stone");
        smelt("gold_ore", "gold_ingot");
        smelt("iron_ore", "iron_ingot");
        smelt("lapis_ore", "lapis_lazuli");
        smelt("log@*", "charcoal");
        smelt("log2@*", "charcoal");
        smelt("netherrack", "nether_brick");
        smelt("potato", "baked_potato");
        smelt("nether_quartz_ore", "quartz", "quartz_ore@32767");
        smelt("sand@*", "glass");
    }

    private void smelt(String input, String output) throws IOException {
        smelt(input, output, input);
    }

    private void smelt(String input, String output, String original) throws IOException {
        if (!input.equals(original)) sortKeys.put(MC + input, MC + original);
        register("electric_furnace", new Stack(MC + input, 1), null, MC + output + "*1", 0);
    }

    private CodeModel code(String path, String method) throws IOException {
        var model = ClassFile.of().parse(require("ic2/core/" + path + ".class"));
        for (var entry : model.methods()) if (entry.methodName().equalsString(method) && entry.code().isPresent())
            return entry.code().get();
        throw new IOException("Missing IC2 registration method " + method);
    }

    private String field(FieldInstruction ref) throws IOException {
        String name = ref.name().stringValue();
        if (!names.containsKey(name)) throw new IOException("Unknown Minecraft registry field " + name);
        return names.get(name);
    }

    private void canner() throws IOException {
        String container = null, input = null, output = null;
        int cans = 1, quantity = 1;
        for (var op : code("block/machine/tileentity/TileEntityCanner", "init")) {
            if (op instanceof FieldInstruction f && f.opcode() == Opcode.GETSTATIC) {
                String name = f.name().stringValue();
                switch (f.owner().asInternalName()) {
                    case "ic2/core/item/type/CraftingItemType" -> container = "ic2:crafting#" + name;
                    case "ic2/core/item/type/NuclearResourceType" -> input = "ic2:nuclear#" + name;
                    case "ic2/core/ref/ItemName" -> output = "ic2:" + name;
                    case "net/minecraft/init/Items" -> input = field(f);
                    case "net/minecraftforge/fluids/FluidRegistry" -> { return; }
                }
            } else if (op instanceof ConstantInstruction c && c.constantValue() instanceof Integer size) {
                if (input == null) cans = size;
                else if (cans == 1) quantity = size;
                else if (size != cans) throw new IOException("Unexpected canning output");
            } else if (op instanceof InvokeInstruction call && call.name().equalsString("addBottleRecipe")) {
                if (input == null || container == null || output == null) throw new IOException("Incomplete canning recipe");
                register("canner", new Stack(input, quantity), new Stack(container, cans), output + "*" + cans, 0);
                input = null;
                cans = quantity = 1;
            }
        }
    }

    private byte[] drops() throws IOException {
        var data = new StringBuilder();
        String item = null;
        float weight = 0;
        for (var op : code("recipe/ScrapboxRecipeManager", "addBuiltinDrops")) {
            if (op instanceof FieldInstruction f && f.opcode() == Opcode.GETSTATIC) {
                String name = f.name().stringValue();
                item = switch (f.owner().asInternalName()) {
                    case "net/minecraft/init/Items", "net/minecraft/init/Blocks" -> field(f);
                    case "ic2/core/ref/ItemName" -> "ic2:" + name;
                    case "ic2/core/item/type/CraftingItemType" -> "ic2:crafting#" + name;
                    case "ic2/core/item/type/DustResourceType" -> "ic2:dust#" + name;
                    case "ic2/core/block/type/ResourceBlock" -> "ic2:resource#" + name;
                    default -> null;
                };
            } else if (op instanceof ConstantInstruction c && c.constantValue() instanceof Float value) {
                weight = value;
            } else if (op instanceof InvokeInstruction call && call.name().equalsString("addDrop")) {
                if (item == null || weight <= 0) throw new IOException("Invalid scrap box registration");
                // The seasonal wooden hoe override is outside the normal drop pool.
                if (weight != 9001) data.append(id(item)).append('\t').append(Math.round(weight * 100)).append('\n');
                item = null;
                weight = 0;
            }
        }
        return table(data, 44, "scrap box");
    }
}
