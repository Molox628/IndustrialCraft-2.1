package ic2.legacy;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;

/** An observation-only Forge test mod. Compile against the universal Forge JAR without MCP mappings. */
@Mod(modid = "ic2_crafting_probe", name = "IC2 crafting registry probe", version = "1",
        dependencies = "required-after:ic2", acceptableRemoteVersions = "*", serverSideOnly = true)
public final class CraftingProbe {
    private static Object read(Object receiver, String name) throws Exception {
        Class<?> type = receiver instanceof Class<?> ? (Class<?>)receiver : receiver.getClass();
        while (type != null) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(receiver);
            } catch (NoSuchFieldException missing) {
                type = type.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static Object call(Object receiver, String name, Object... args) throws Exception {
        for (Method m : receiver.getClass().getMethods()) {
            if (!name.equals(m.getName()) || m.getParameterCount() != args.length) continue;
            m.setAccessible(true);
            try {
                return m.invoke(receiver, args);
            } catch (IllegalArgumentException overload) {
                // An unrelated overload has the same number of parameters.
            }
        }
        throw new NoSuchMethodException(receiver.getClass().getName() + "." + name);
    }

    private static String quote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r") + "\"";
    }
    private static String stack(Object stack) throws Exception {
        if (Boolean.TRUE.equals(call(stack, "func_190926_b"))) return "empty";
        Object item = call(stack, "func_77973_b");
        return call(item, "getRegistryName") + "@" + call(stack, "func_77960_j") + "*" + call(stack, "func_190916_E");
    }
    private static String nbt(Object stack) throws Exception {
        Object value = call(stack, "func_77978_p");
        return value == null ? "" : value.toString();
    }
    private static String ingredient(Object value) throws Exception {
        switch (value.getClass().getSimpleName()) {
            case "RecipeInputItemStack":
            case "RecipeInputItemStackExact": {
                Object input = read(value, "input");
                String item = stack(input);
                String exact = value.getClass().getSimpleName().endsWith("Exact") ? "exact:" : "";
                return quote(exact + item.substring(0, item.lastIndexOf('*') + 1) + read(value, "amount") + nbt(input));
            }
            case "RecipeInputOreDict": {
                Object meta = read(value, "meta");
                return quote("ore:" + read(value, "input") + (meta == null ? "" : "@" + meta) + "*" + read(value, "amount"));
            }
            case "RecipeInputFluidContainer": {
                Object fluid = read(value, "fluid");
                return quote("fluid:" + (fluid == null ? "empty" : call(fluid, "getName")) + "*" + read(value, "amount"));
            }
            case "RecipeInputMultiple": {
                List<String> alternatives = new ArrayList<>();
                for (Object input : (Object[])read(value, "inputs")) alternatives.add(ingredient(input));
                return "[" + String.join(",", alternatives) + "]";
            }
            case "RecipeInputClass":
                return quote("class:" + ((Class<?>)read(value, "type")).getName() + "*" + read(value, "amount"));
            default: {
                List<String> choices = new ArrayList<>();
                for (Object stack : (Iterable<?>)call(value, "getInputs")) choices.add(quote(stack(stack) + nbt(stack)));
                if (choices.isEmpty()) throw new IllegalArgumentException("No inputs for " + value.getClass().getName());
                return "[" + String.join(",", choices) + "]";
            }
        }
    }

    private static String row(int id, Object recipe) throws Exception {
        Object result = call(recipe, "func_77571_b");
        String output = stack(result), translation = "";
        if (!output.equals("empty")) translation = String.valueOf(call(result, "func_77977_a"));
        int width = 0, height = 0;
        String hidden = "", consuming = "", mirror = "", special = "";
        List<String> inputs = new ArrayList<>();
        String type = recipe.getClass().getSimpleName();
        if (type.equals("AdvRecipe") || type.equals("ColourCarryingRecipe") || type.equals("AdvShapelessRecipe")) {
            hidden = read(recipe, "hidden").toString();
            consuming = read(recipe, "consuming").toString();
            Object[] entries = (Object[])read(recipe, "input");
            if (type.equals("AdvShapelessRecipe")) {
                for (Object input : entries) inputs.add(ingredient(input));
            } else {
                width = (Integer)read(recipe, "inputWidth");
                height = (Integer)read(recipe, "inputHeight");
                int mask = ((int[])read(recipe, "masks"))[0];
                mirror = String.valueOf(read(recipe, "inputMirrored") != null);
                int cursor = 0;
                for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
                    int bit = 8 - y * 3 - x;
                    inputs.add((mask & (1 << bit)) == 0 ? "null" : ingredient(entries[cursor++]));
                }
                if (cursor != entries.length) throw new AssertionError("Grid size mismatch for ic2:" + id);
            }
        } else if (type.equals("GradualRecipe")) {
            Object material = read(recipe, "chargeMaterial");
            inputs.add(quote(stack(material) + nbt(material)));
            hidden = read(recipe, "hidden").toString();
            special = "charge=" + read(recipe, "amount");
        } else if (type.equals("ArmorDyeingRecipe")) {
            inputs.add(ingredient(read(recipe, "armour")));
            special = "armor-dyeing";
        } else {
            special = "custom";
        }
        String line = String.join("\t", "ic2:" + id, output, recipe.getClass().getName(),
                Integer.toString(width), Integer.toString(height), "[" + String.join(",", inputs) + "]",
                hidden, consuming, mirror, special, translation, nbt(result));
        if (line.contains("\r") || line.contains("\n")) throw new AssertionError("Unexpected line break in " + id);
        return line;
    }

    private static Object sampleItem(String id, int metadata) throws Exception {
        Class<?> itemClass = Class.forName("net.minecraft.item.Item");
        Object item = itemClass.getMethod("func_111206_d", String.class).invoke(null, id);
        if (item == null) throw new AssertionError("Missing sample item " + id);
        return Class.forName("net.minecraft.item.ItemStack").getConstructor(itemClass, int.class, int.class)
                .newInstance(item, 1, metadata);
    }

    /** Fill a disposable crafting grid without opening a GUI or requiring a connected player. */
    @SuppressWarnings("unchecked")
    private static String sample(int id, Object recipe) throws Exception {
        Class<?> gridType = Class.forName("net.minecraft.inventory.InventoryCrafting");
        Object grid = gridType.getConstructor(Class.forName("net.minecraft.inventory.Container"), int.class, int.class)
                .newInstance(null, 3, 3);
        List<Object> slots = null;
        for (Field field : gridType.getDeclaredFields()) {
            if (!List.class.isAssignableFrom(field.getType())) continue;
            field.setAccessible(true);
            slots = (List<Object>)field.get(grid);
            break;
        }
        if (slots == null || slots.size() != 9) throw new AssertionError("Cannot access the 3 by 3 crafting grid");
        String kind = recipe.getClass().getSimpleName();
        if (kind.equals("ArmorDyeingRecipe")) {
            slots.set(0, sampleItem("ic2:quantum_helmet", 0));
            slots.set(1, sampleItem("minecraft:dye", 1));
        } else if (kind.equals("JetpackAttachmentRecipe")) {
            slots.set(0, sampleItem("minecraft:iron_chestplate", 0));
            slots.set(1, sampleItem("ic2:jetpack_electric", 0));
            List<?> plates = (List<?>)call(read(recipe, "attachmentPlate"), "getInputs");
            slots.set(2, call(plates.get(0), "func_77946_l"));
        } else if (kind.equals("GradualRecipe")) {
            Object damaged = call(call(recipe, "func_77571_b"), "func_77946_l");
            Object item = call(damaged, "func_77973_b");
            call(item, "setCustomDamage", damaged, (Integer)call(item, "getMaxCustomDamage", damaged) - 1);
            slots.set(0, damaged);
            slots.set(1, call(read(recipe, "chargeMaterial"), "func_77946_l"));
        } else throw new AssertionError("No dynamic sample for " + kind);
        List<String> inputs = new ArrayList<>();
        for (Object slot : slots) if (!stack(slot).equals("empty")) inputs.add(quote(stack(slot) + nbt(slot)));
        Object actual = call(recipe, "func_77572_b", grid);
        if (stack(actual).equals("empty")) throw new AssertionError("Empty dynamic sample for ic2:" + id);
        return String.join("\t", "ic2:" + id, stack(actual), "[" + String.join(",", inputs) + "]", nbt(actual));
    }

    private static String lean(Object material) throws Exception {
        Object item = call(material, "getItem");
        Object tag = call(material,"getNbt");
        return call(item,"getRegistryName") + "@" + call(material,"getMeta") + "*" + call(material,"getSize")
                + (tag == null ? "" : tag.toString());
    }

    private static String materials(List<?> stacks) throws Exception {
        List<String> values = new ArrayList<>();
        for (Object material : stacks) values.add(quote(lean(material)));
        java.util.Collections.sort(values);
        return "[" + String.join(",",values) + "]";
    }

    /** Export the resolver inputs separately from the resulting prices to permit independent replay. */
    private static void transformations(Class<?> graph) throws Exception {
        Object index=read(Class.forName("ic2.core.uu.UuIndex"),"instance");
        List<String> rows = new ArrayList<>();
        Map<?,?> nodes = (Map<?,?>)read(graph,"nodes");
        for (String group : new String[]{"resolvers","lateResolvers"}) {
            for (Object resolver : (List<?>)read(index,group)) {
                boolean late = group.equals("lateResolvers");
                List<?> transforms = (List<?>)(late ? call(resolver,"getTransformations",nodes.keySet())
                        : call(resolver,"getTransformations"));
                for (Object transformation : transforms) {
                    Method merge = transformation.getClass().getDeclaredMethod("merge");
                    merge.setAccessible(true);
                    merge.invoke(transformation);
                    List<String> inputs = new ArrayList<>();
                    for (Object groupIn : (List<?>)read(transformation,"inputs"))
                        inputs.add(materials((List<?>)groupIn));
                    java.util.Collections.sort(inputs);
                    rows.add(resolver.getClass().getSimpleName() + "\t" + read(transformation,"transformCost")
                            + "\t[" + String.join(",", inputs) + "]\t" + materials((List<?>)read(transformation,"outputs")));
                }
            }
        }
        java.util.Collections.sort(rows);
        rows.add(0,"resolver\tcost\tinputs\toutputs");
        Files.write(Paths.get("uu-rules.tsv"),rows,StandardCharsets.UTF_8);
        List<String> base = new ArrayList<>();
        base.add("key\tpattern\tvalue");
        Method parse = Class.forName("ic2.core.util.ConfigUtil").getMethod("asStack", String.class);
        List<String> data = new ArrayList<>();
        try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(
                index.getClass().getResourceAsStream("/assets/ic2/config/uu_scan_values.ini"),StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null;) data.add(line);
        }
        data.add("IC2:misc_resource#iridium_ore = 12000");
        data.add("IC2:misc_resource#iridium_shard = 1333");
        for (String line : data) {
            if (line.trim().startsWith(";") || !line.contains("=")) continue;
            String key = line.split("=",2)[0].trim();
            Object sample = parse.invoke(null,key);
            if (sample == null || stack(sample).equals("empty")) continue;
            base.add(key + "\t" + stack(sample) + nbt(sample) + "\t" + line.split("=",2)[1].trim());
        }
        Files.write(Paths.get("uu-input.tsv"),base,StandardCharsets.UTF_8);
    }

    /** Query the same IC2 provider used by both InvSlotConsumableFuel and InvSlotDischarge. */
    private static void fuels() throws Exception {
        Object info = read(Class.forName("ic2.api.info.Info"), "itemInfo");
        Method parse = Class.forName("net.minecraft.nbt.JsonToNBT").getMethod("func_180713_a", String.class);
        Class<?> graph = Class.forName("ic2.core.uu.UuGraph");
        Method find = graph.getMethod("find", Class.forName("net.minecraft.item.ItemStack"));
        Method value = graph.getMethod("get", Class.forName("net.minecraft.item.ItemStack"));
        List<String> scanned = new ArrayList<>();
        scanned.add("index\tstack\tpattern\tvalue");
        List<String> report = new ArrayList<>();
        report.add("index\tstack\tnoLava\twithLava\tenergy\tremainder");
        List<String> catalog = Files.readAllLines(Paths.get("creative.tsv"), StandardCharsets.UTF_8);
        catalog.remove(0);
        for (String id : ("coal coal_block stick blaze_rod sapling log planks wooden_slab wooden_pickaxe reeds cactus "
                + "lava_bucket redstone boat bowl ladder bow wool wooden_pressure_plate chest bookshelf carpet "
                + "trapdoor wooden_door sign fence fence_gate banner fishing_rod wooden_button").split(" ")) {
            catalog.add("minecraft:" + id + "\t0\t1\t");
        }
        for (int i = 0; i < catalog.size(); i++) {
            String[] fields = catalog.get(i).split("\t", -1);
            Object sample = sampleItem(fields[0], Integer.parseInt(fields[1]));
            if (!fields[3].isEmpty()) call(sample, "func_77982_d", parse.invoke(null,fields[3]));
            Object pattern = find.invoke(null, sample);
            scanned.add(i + "\t" + stack(sample) + nbt(sample) + "\t" + stack(pattern) + nbt(pattern) + "\t" +
                    (stack(pattern).equals("empty") ? "Infinity" : value.invoke(null,pattern)));
            int noLava = (Integer)call(info, "getFuelValue", sample, false);
            int withLava = (Integer)call(info, "getFuelValue", sample, true);
            int energy = ((Number)call(info, "getEnergyValue", sample)).intValue();
            if (noLava == 0 && withLava == 0 && energy == 0) continue;
            Object item = call(sample, "func_77973_b");
            String left = (Boolean)call(item, "hasContainerItem", sample) ? stack(call(item, "getContainerItem", sample)) : "";
            report.add(i + "\t" + stack(sample) + nbt(sample) + "\t" + noLava + "\t" + withLava + "\t" + energy + "\t" + left);
        }
        Files.write(Paths.get("fuels.tsv"), report, StandardCharsets.UTF_8);
        Files.write(Paths.get("patterns.tsv"), scanned, StandardCharsets.UTF_8);
        List<String> prices = new ArrayList<>();
        java.util.Iterator<?> it = (java.util.Iterator<?>)graph.getMethod("iterator").invoke(null);
        while (it.hasNext()) {
            Map.Entry<?,?> entry = (Map.Entry<?,?>)it.next();
            Object key = entry.getKey();
            prices.add(stack(key)+nbt(key)+"\t"+entry.getValue());
        }
        java.util.Collections.sort(prices);
        prices.add(0, "pattern\tvalue");
        Files.write(Paths.get("prices.tsv"),prices,StandardCharsets.UTF_8);
        transformations(graph);
    }

    @Mod.EventHandler
    public void started(FMLServerStartedEvent event) throws Exception {
        if (!Files.isRegularFile(Paths.get("crafting.scratch"))) throw new IllegalStateException("Missing temporary server marker");
        Object registry = read(Class.forName("net.minecraftforge.fml.common.registry.ForgeRegistries"), "RECIPES");
        Map<Integer, String> samples = new TreeMap<>();
        Map<Integer, String> numbered = new TreeMap<>();
        for (Object name : (Set<?>)call(registry, "getKeys")) {
            String key = name.toString();
            if (!key.matches("ic2:[0-9]+")) continue;
            int id = Integer.parseInt(key.substring(4));
            Object recipe = call(registry, "getValue", name);
            if (!key.equals(String.valueOf(call(recipe, "getRegistryName"))))
                throw new AssertionError("Recipe registry mismatch for " + key);
            String data = row(id, recipe);
            if (data.contains("\tempty\t") || recipe.getClass().getSimpleName().equals("GradualRecipe"))
                samples.put(id, sample(id, recipe));
            if (numbered.put(id, data) != null) throw new AssertionError("Duplicate " + key);
        }
        List<String> rows = new ArrayList<>();
        rows.add("id\toutput\trecipeClass\twidth\theight\tinputs\thidden\tconsuming\tmirrored\tspecial\ttranslationKey\toutputNbt");
        rows.addAll(numbered.values());
        Files.write(Paths.get("crafting.tsv"), rows, StandardCharsets.UTF_8);
        rows.clear();
        rows.add("id\toutput\tinputs\toutputNbt");
        rows.addAll(samples.values());
        Files.write(Paths.get("dynamic.tsv"), rows, StandardCharsets.UTF_8);
        fuels();
        Files.createFile(Paths.get("crafting.pass"));
    }
}
