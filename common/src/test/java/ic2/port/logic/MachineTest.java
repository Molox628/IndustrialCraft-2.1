package ic2.port.logic;

import ic2.port.PrivateReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Replays end-of-tick samples from the original 1.12.2 Forge server. */
public final class MachineTest {
    private static final String AIR = "minecraft:air";
    private static final String COPPER = "ic2:crushed_copper";

    private static final Path reference = Path.of(System.getProperty("ic2.reference",
            Files.isDirectory(Path.of("reference")) ? "reference" : "../reference"));

    private static final class Inventory implements Machine.Slots {
        private final String[] items = new String[11];
        private final int[] counts = new int[11];

        Inventory(String input, int count) { java.util.Arrays.fill(items, AIR); set(0, input, count); }
        public String item(int slot) { return items[slot]; }
        public int count(int slot) { return counts[slot]; }

        public void set(int slot, String id, int count) {
            if (count < 0 || count > 64 || (count == 0) != AIR.equals(id)) {
                throw new AssertionError("Invalid slot " + slot + " " + id + " x" + count);
            }
            items[slot] = id;
            counts[slot] = count;
        }
    }

    @ic2.port.assets.RequiresImport
    @Test void matchesEveryTickOfOriginalGeneratorLine() throws IOException {
        List<String> rows = Files.readAllLines(reference.resolve("generator-macerator.tsv"));
        equal(441, rows.size(), "power trace length");
        Machine gen = new Machine("generator"), box = new Machine("batbox"), mill = new Machine("macerator");
        Inventory coal = new Inventory("minecraft:coal", 1), ore = new Inventory("minecraft:raw_copper", 1);
        Inventory empty = new Inventory(AIR, 0);
        for (int t = 1; t <= 440; t++) {
            gen.tick(coal);
            box.tick(empty);
            mill.tick(ore);
            if (t >= 3) {
                box.transferTo(mill, 32);
                gen.transferTo(box, 32);
            }
            equal(rows.get(t), t + "\t" + gen.fuel() + "\t" + gen.energy() + "\t" + box.energy()
                    + "\t" + mill.energy() + "\t" + mill.progress() + "\t" + ore.count(0) + "\t" + ore.count(1), "line tick " + t);
        }
        equal(AIR, coal.item(0), "fuel consumed");
        equal(COPPER, ore.item(1), "crushed ore");
    }

    @ic2.port.assets.RequiresImport
    @Test void matchesPowerLossAndBlockedSlots() throws IOException {
        List<String> rows = Files.readAllLines(reference.resolve("machine-trace.tsv"));
        equal(441, rows.size(), "isolated trace length");
        Machine mill = new Machine("macerator"), canner = new Machine("canner");
        Inventory ore = new Inventory("minecraft:copper_ore", 2), food = new Inventory("minecraft:cookie", 2);
        food.set(2, "ic2:tin_can", 2);
        mill.restore(30, 0, 0);
        canner.restore(800, 0, 0);
        for (int t = 1; t <= 440; t++) {
            mill.tick(ore);
            canner.tick(food);
            equal(rows.get(t), t + sample(mill, ore, COPPER) + sample(canner, food, "ic2:filled_tin_can")
                    + "\t" + food.count(2), "isolated tick " + t);
            // Same mutations, after sampling, as tools/MachineTrace.java.
            switch (t) {
                case 15 -> food.set(2, "ic2:tin_can", 1);
                case 20 -> {
                    food.set(2, "ic2:tin_can", 4);
                    mill.restore(mill.energy() + 1000, 0, mill.progress());
                    canner.restore(canner.energy() + 820, 0, canner.progress());
                }
                case 35 -> ore.set(1, COPPER, 63);
                case 45 -> ore.set(1, COPPER, 62);
                case 230 -> food.set(0, AIR, 0);
                case 235 -> food.set(0, "minecraft:cookie", 1);
                case 360 -> ore.set(1, AIR, 0);
                case 420 -> canner.restore(canner.energy() + 80, 0, canner.progress());
            }
        }
    }

    private static String sample(Machine machine, Inventory slots, String output) {
        if (slots.count(1) > 0) equal(output, slots.item(1), machine.id());
        return "\t" + machine.energy() + "\t" + machine.progress() + "\t" + slots.count(0) + "\t" + slots.count(1);
    }

    @ic2.port.assets.RequiresImport
    @Test void bothKindsOfGemDiamondUseTheOriginalMaceratorRecipe() {
        for (String id : List.of("ic2:industrial_diamond", "minecraft:diamond")) {
            var mill = new Machine("macerator");
            var inventory = new Inventory(id, 1);
            mill.restore(600, 0, 0);
            for (int i = 0; i < 299; i++) mill.tick(inventory);
            equal(0, inventory.count(1), "Early output " + id);
            mill.tick(inventory);
            equal(0, inventory.count(0), id);
            equal("ic2:diamond_dust", inventory.item(1), id);
            equal(1, inventory.count(1), id);
            equal(0, mill.energy(), id);
        }
    }

    @ic2.port.assets.RequiresImport
    @Test void matchesOriginalMachineRates() throws IOException {
        int checked = 0;
        for (String line : Files.readAllLines(reference.resolve("machines.tsv"))) {
            String[] cols = line.split("\t");
            if (cols[0].equals("machine")) continue;
            Machine m = new Machine(cols[0]);
            equal(Integer.parseInt(cols[2]), m.duration(), m.id());
            equal(Integer.parseInt(cols[3]), m.capacity(), m.id());
            Inventory slots = switch (m.id()) {
                case "recycler" -> new Inventory("minecraft:stick", 1);
                case "compressor" -> new Inventory("minecraft:clay_ball", 4);
                case "extractor" -> new Inventory("ic2:resin", 1);
                case "electric_furnace" -> new Inventory(COPPER, 1);
                case "canner" -> new Inventory("minecraft:cookie", 1);
                default -> throw new AssertionError(m.id());
            };
            if (m.id().equals("canner")) slots.set(2, "ic2:tin_can", 2);
            m.restore(m.duration() * Integer.parseInt(cols[1]), 0, 0);
            for (int t = 0; t < m.duration(); t++) m.tick(slots);
            equal(0, m.energy(), m.id() + " EU");
            equal(Integer.parseInt(cols[4]), slots.count(1), m.id() + " output");
            checked++;
        }
        equal(5, checked, "reference machine rates");
    }

    @Test void batteryComparatorFloorsTheStoredFraction() {
        var box = new Machine("batbox");
        equal(40000, box.capacity(), "BatBox capacity");
        int[][] examples = {{0, 0}, {2666, 0}, {2667, 1}, {20000, 7}, {39999, 14}, {40000, 15}};
        for (int[] example : examples) {
            box.restore(example[0], 0, 0);
            equal(example[1], box.comparatorLevel(), "comparator at " + example[0] + " EU");
        }
    }

    @Test void limits() {
        Machine generator = new Machine("generator"), box = new Machine("batbox"), mill = new Machine("macerator");
        Inventory fuel = new Inventory("minecraft:dirt", 1);
        generator.tick(fuel);
        equal(0, generator.energy(), "invalid fuel");
        equal(1, fuel.count(0), "invalid fuel untouched");
        fuel.set(0, "minecraft:coal_block", 1);
        generator.restore(3995, 0, 0);
        generator.tick(fuel);
        equal(1, fuel.count(0), "no room for next burn");
        generator.restore(3990, 0, 0);
        generator.tick(fuel);
        generator.tick(fuel);
        equal(4000, generator.energy(), "generator capacity");
        equal(3998, generator.fuel(), "ongoing burn at capacity");
        equal(31, generator.transferTo(box, 31), "partial transfer");
        equal(0, box.transferTo(mill, 32), "no partial BatBox packet");
        equal(1, generator.transferTo(box, 100), "shared output budget");
        equal(0, generator.transferTo(mill, 32), "spent output budget");
        mill.restore(1198, 0, 0);
        equal(2, box.transferTo(mill, 32), "receiver space");
        equal(30, box.energy(), "retained EU");
        equal(0, mill.transferTo(box, 32), "sink cannot send");
        equal(0, box.transferTo(generator, 32), "source cannot receive");
        reject(mill, 1201, 0, 0);
        reject(mill, 0, 1, 0);
        reject(mill, 0, 0, 300);
        reject(generator, -1, 0, 0);
        reject(generator, 0, 4001, 0);
    }

    private static void reject(Machine m, int eu, int fuel, int progress) {
        int before = m.energy();
        try {
            m.restore(eu, fuel, progress);
            throw new AssertionError("Invalid state accepted for " + m.id());
        } catch (IllegalArgumentException expected) {
            equal(before, m.energy(), "failed restore");
        }
    }

    private static void equal(Object expected, Object actual, String label) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(label + " expected " + expected + ", got " + actual);
        }
    }

    static boolean hasMachineRecipes() {
        return Files.isRegularFile(PrivateReference.MACHINE_RECIPES);
    }

    @EnabledIf("hasMachineRecipes")
    @ic2.port.assets.RequiresImport
    @Test void everyLegacyRecipeIsMappedAndExecutes() throws IOException {
        List<String> legacy = Files.readAllLines(PrivateReference.MACHINE_RECIPES);
        var source = Objects.requireNonNull(MachineTest.class.getResourceAsStream("/ic2/machine-recipes.tsv"));
        List<String> rows;
        try (var reader = new java.io.BufferedReader(new java.io.InputStreamReader(source, java.nio.charset.StandardCharsets.UTF_8))) {
            rows = reader.lines().skip(1).toList();
        }
        Set<Integer> covered = new HashSet<>();
        for (String row : rows) {
            String[] fields = row.split("\t");
            int index = Integer.parseInt(fields[0]) - 1;
            String[] original = legacy.get(index).split("\t");
            covered.add(index);
            Machine machine = new Machine(fields[1]);
            int mode = Integer.parseInt(fields[2]), requirement = Integer.parseInt(fields[6]);
            String[] inputs = original[1].split("[+]");
            String main = inputs[inputs.length - 1].split("[|]")[0];
            String item = fields[3].split("[*]")[0];
            var slots = new Inventory(item, amount(main));
            machine.restoreExtras(mode, machine.id().equals("blast_furnace") ? 50001
                    : machine.id().equals("centrifuge") ? requirement : 0, machine.fillTank(8000, true));
            equal(true, machine.accepts(0, item), row);
            if (inputs.length > 1) {
                String other = fields[4].split("[*]")[0];
                equal(true, machine.accepts(2, other), row);
                slots.set(2, other, amount(inputs[0]));
            }
            if (machine.id().equals("block_cutter")) slots.set(2, "ic2:diamond_block_cutting_blade", 1);
            machine.restore(machine.capacity(), 0, machine.duration() - 1);
            machine.tick(slots);
            String adjusted = machine.id().equals("compressor") ? switch (item) {
                case "ic2:water_cell" -> "ic2:fluid_cell";
                case "minecraft:water_bucket" -> "minecraft:bucket";
                default -> AIR;
            } : AIR;
            equal(adjusted, slots.item(0), row);
            equal(adjusted.equals(AIR) ? 0 : 1, slots.count(0), row);
            if (inputs.length > 1) equal(AIR, slots.item(2), row);
            String[] outputs = original[2].split("[+]");
            String[] expected = fields[5].split("[+]");
            equal(outputs.length, expected.length, row);
            int slot = 0;
            for (int i = 0; i < expected.length; i++) {
                int remaining = amount(outputs[i]);
                while (remaining > 0) {
                    int output = new int[]{1, 4, 5}[slot++];
                    String product = expected[i].split("[*]")[0];
                    equal(product, slots.item(output), row);
                    int count = Math.min(remaining, slots.maxStack(product));
                    equal(count, slots.count(output), row);
                    remaining -= count;
                }
            }
        }
        equal(355, covered.size(), "original rows mapped");
        equal(legacy.size() - 1, covered.size(), "original coverage");
        equal((long)rows.size(), Recipes.all().stream().filter(r -> !r.machine().equals("canner")
                || r.secondary().id().equals("ic2:tin_can") || r.secondary().id().equals("ic2:fuel_rod")).count(),
                "machine registry size without fluid enrichments");
    }

    @ic2.port.assets.RequiresImport
    @Test void upgradesChangeDemandAndPreserveRunningFraction() {
        Machine mill = new Machine("macerator");
        Inventory slots = new Inventory("minecraft:raw_iron", 1);
        mill.restore(600, 0, 150);
        slots.set(7, "ic2:overclocker_upgrade", 2);
        slots.set(8, "ic2:transformer_upgrade", 1);
        slots.set(10, "ic2:energy_storage_upgrade", 3);
        mill.configure(slots);
        equal(147, mill.duration(), "two overclockers");
        equal(73, mill.progress(), "preserved progress");
        equal(2, mill.tier(), "transformer");
        equal(31335, mill.capacity(), "energy storage");
        mill.tick(slots);
        equal(595, mill.energy(), "5 EU/t");
        mill.restore(30000, 0, 146);
        slots.set(10, AIR, 0);
        mill.tick(slots);
        equal(1330, mill.energy(), "removed storage");
        equal("ic2:crushed_iron", slots.item(1), "output");
    }

    @ic2.port.assets.RequiresImport
    @Test void washerReturnsBucketAndRequiresAllOutputSlots() {
        Machine washer = new Machine("ore_washing_plant");
        Inventory slots = new Inventory("ic2:crushed_lead", 1);
        slots.set(2, "minecraft:water_bucket", 1);
        slots.set(5, "minecraft:stone", 1);
        washer.restore(8000, 0, 0);
        washer.tick(slots);
        equal("minecraft:bucket", slots.item(6), "empty bucket");
        equal(1000, washer.water(), "tank");
        washer.tick(slots);
        equal(8000, washer.energy(), "blocked");
        equal(1, slots.count(0), "blocked input");
        slots.set(5, AIR, 0);
        for (int i = 0; i < 500; i++) washer.tick(slots);
        equal(0, washer.water(), "water used");
        equal("ic2:purified_lead", slots.item(1), "purified ore");
        equal("ic2:small_sulfur_dust", slots.item(4), "secondary product");
        equal(3, slots.count(4), "sulfur yield");
        equal("ic2:stone_dust", slots.item(5), "stone dust");
    }

    @ic2.port.assets.RequiresImport
    @Test void centrifugeHeatsBeforeProcessing() {
        Machine centrifuge = new Machine("centrifuge");
        Inventory ore = new Inventory(COPPER, 1);
        centrifuge.restore(30000, 0, 0);
        for (int i = 0; i < 500; i++) centrifuge.tick(ore);
        equal(0, centrifuge.progress(), "warm up only");
        equal(500, centrifuge.heat(), "500 HU");
        equal(29500, centrifuge.energy(), "warm-up EU");
        for (int i = 0; i < 500; i++) centrifuge.tick(ore);
        equal("ic2:small_tin_dust", ore.item(1), "tin dust");
        equal("ic2:copper_dust", ore.item(4), "copper dust");
        equal("ic2:stone_dust", ore.item(5), "stone dust");
        equal(5001, centrifuge.energy(), "energy after cooling starts");
    }

    @ic2.port.assets.RequiresImport
    @Test void heaterAndBlastFurnaceUseHeatAndAir() {
        Machine furnace = new Machine("blast_furnace"), heater = new Machine("electric_heat_generator");
        Inventory slots = new Inventory("minecraft:iron_ingot", 1);
        Inventory coils = new Inventory("ic2:coil", 1);
        slots.set(2, "ic2:air_cell", 6);
        for (int t = 0; t < 12000 && slots.count(0) > 0; t++) {
            heater.insertEu(heater.capacity() - heater.energy());
            heater.tick(coils);
            furnace.addHeat(heater.drawHeat(furnace.requestedHeat(slots)));
            furnace.tick(slots);
        }
        equal("ic2:steel_ingot", slots.item(1), "steel");
        equal("ic2:slag", slots.item(4), "slag");
        equal("ic2:fluid_cell", slots.item(6), "empty cells");
        equal(6, slots.count(6), "6 cells");
        equal(0, furnace.water(), "6000 mB used");
    }

    @ic2.port.assets.RequiresImport
    @Test void cutterChecksHardnessAndKeepsItsBlade() {
        Machine cutter = new Machine("block_cutter");
        Inventory slots = new Inventory("minecraft:iron_block", 1);
        slots.set(2, "ic2:iron_block_cutting_blade", 1);
        cutter.restore(1800, 0, 0);
        cutter.tick(slots);
        equal(1800, cutter.energy(), "soft blade");
        slots.set(2, "ic2:steel_block_cutting_blade", 1);
        for (int i = 0; i < 450; i++) cutter.tick(slots);
        equal(9, slots.count(1), "nine plates");
        equal(1, slots.count(2), "blade");
    }

    @ic2.port.assets.RequiresImport
    @Test void ironFurnaceUsesOneCoalForTenOperations() {
        Machine furnace = new Machine("iron_furnace");
        Inventory slots = new Inventory("ic2:tin_dust", 11);
        slots.set(2, "minecraft:coal", 1);
        for (int t = 0; t < 1610; t++) furnace.tick(slots);
        equal(1, slots.count(0), "eleventh ore remains");
        equal("ic2:tin_ingot", slots.item(1), "tin");
        equal(10, slots.count(1), "ten ingots");
        equal(0, furnace.fuel(), "burn finished");
    }

    @ic2.port.assets.RequiresImport
    @Test void enrichmentPreservesTheReactionRatios() {
        for (String fluid : List.of("ic2:distilled_water_cell", "ic2:water_cell")) {
            int quantity = fluid.equals("ic2:water_cell") ? 8 : 1;
            var machine = new Machine("canner");
            var inventory = new Inventory("ic2:lapis_dust", 8);
            inventory.set(2, fluid, 1);
            equal(false,machine.accepts(0,"ic2:lapis_dust"),"solid recipes do not include enrichment");
            equal(false,machine.accepts(2,fluid),"water is not an empty can");
            machine.restore(800,0,199);
            machine.tick(inventory);
            equal(800,machine.energy(),"solid mode does not use liquid recipes");
            equal(fluid,inventory.item(2),"wrong mode leaves the water in its cell");
            equal(8,inventory.count(0),"wrong mode leaves the additive");
            machine.cannerEvent(MachineCanner.ENRICH);
            inventory.set(2,"ic2:fluid_cell",1);
            String input = FluidContainers.CELLS.get(fluid);
            equal(1000L,machine.canner().fill(input,1000,false),fluid);
            machine.restore(800, 0, 0);
            for (int i = 0; i < 200; i++) machine.tick(inventory);
            equal(8 - quantity, inventory.count(0), fluid);
            equal(AIR, inventory.item(2), fluid);
            equal("ic2:coolant_cell", inventory.item(1), fluid);
        }
    }

    @Test void recyclerDoesNotConsumeUpgradeModules() {
        var recycler = new Machine("recycler");
        for (String upgrade : List.of("overclocker","redstone_inverter","energy_storage","transformer",
                "advanced_pulling","advanced_ejector","pulling","ejector","fluid_pulling","fluid_ejector","remote_interface")) {
            String id = "ic2:"+upgrade+"_upgrade";
            Inventory inventory = new Inventory(id, 1);
            recycler.restore(90,0,44);
            recycler.tick(inventory);
            equal(false,recycler.accepts(0,id),id);
            equal(90,recycler.energy(),id);
            equal(1,inventory.count(0),id);
            equal(id,inventory.item(0),id);
        }
    }

    @ic2.port.assets.RequiresImport
    @Test void scrapDistributionMatchesTheOriginalNormalWeights() {
        var counts = new java.util.HashMap<String,Integer>();
        for (int roll = 0; roll < ScrapBox.TOTAL; roll++) counts.merge(ScrapBox.draw(roll), 1, Integer::sum);
        equal(44, counts.size(), "scrap box outcomes");
        equal(5170, ScrapBox.TOTAL, "scrap box weights");
        equal(501, counts.get("minecraft:wooden_hoe"), "wooden hoe weight");
        equal(10, counts.get("minecraft:diamond"), "diamond weight");
        equal(70, counts.get("ic2:tin_ore"), "tin ore weight");
    }

    @ic2.port.assets.RequiresImport
    @Test void uuUsesTheCheapestInputAndDividesByProductCount() {
        var index = new UuIndex();
        index.add(List.of(new UuIndex.Ingredient(List.of("minecraft:diamond", "minecraft:cobblestone"), 3)),
                new Recipes.Stack("test:sample", 2), 1);
        index.resolve();
        equal(0.01, index.milliBuckets("minecraft:cobblestone"), "one unit");
        equal(2.0, index.get("test:sample"), "three units plus one per craft, two products");
        equal(120.0, index.milliBuckets("ic2:iridium_ore"), "iridium");
        equal(Double.POSITIVE_INFINITY, index.get("test:unmapped"), "non-replicable");
    }

    @Test void fluidsCannotChangeContainerKind() {
        equal("ic2:air_bucket", FluidContainers.fill("minecraft:bucket", "ic2:air"), "air bucket");
        equal("minecraft:water_bucket", FluidContainers.fill("minecraft:bucket", "minecraft:water"), "water bucket");
        equal("ic2:water_cell", FluidContainers.fill("ic2:fluid_cell", "minecraft:water"), "water cell");
        for (var entry : FluidContainers.CELLS.entrySet()) {
            String empty = entry.getKey().endsWith("bucket") ? "minecraft:bucket" : "ic2:fluid_cell";
            equal(entry.getKey(), FluidContainers.fill(empty, entry.getValue()), "round trip");
        }
    }

    static List<String> canningRecipes() throws IOException {
        return Files.readAllLines(PrivateReference.MACHINE_RECIPES).stream()
                .filter(row -> row.startsWith("cannerBottle\tic2:crafting@10*")).toList();
    }

    @ic2.port.assets.RequiresImport
    @ParameterizedTest(name = "{0}")
    @EnabledIf("hasMachineRecipes")
    @MethodSource("canningRecipes")
    void canningIsAtomicOnLastTick(String row) {
        String[] fields = row.split("\t");
        String[] inputs = fields[1].split("[+]");
        String food = modernId(inputs[1]);
        int needed = amount(inputs[1]), tins = amount(inputs[0]), produced = amount(fields[2]);
        String filled = modernId(fields[2]);
        Machine canner = new Machine("canner");
        for (String test : List.of("food", "tins", "space", "wrong item", "exact fit")) {
            int extra = food.equals("minecraft:cake") || food.equals("minecraft:mushroom_stew") ? 0 : 1;
            Inventory inv = new Inventory(food, needed + extra);
            inv.set(1, filled, 64 - produced);
            inv.set(2, "ic2:tin_can", tins + 1);
            switch (test) {
                case "food" -> inv.set(0, needed == 1 ? AIR : food, needed - 1);
                case "tins" -> inv.set(2, tins == 1 ? AIR : "ic2:tin_can", tins - 1);
                case "space" -> inv.set(1, filled, 65 - produced);
                case "wrong item" -> inv.set(1, "minecraft:stone", 1);
            }
            String[] before = inv.items.clone();
            int[] counts = inv.counts.clone();
            canner.restore(4, 0, 199);
            canner.tick(inv);
            equal(0, canner.progress(), test);
            if (test.equals("exact fit")) {
                equal(0, canner.energy(), test);
                equal(extra, inv.count(0), test);
                equal(64, inv.count(1), test);
                equal(filled, inv.item(1), test);
                equal(1, inv.count(2), test);
            } else {
                equal(4, canner.energy(), test);
                for (int slot = 0; slot < 3; slot++) {
                    equal(before[slot], inv.item(slot), test);
                    equal(counts[slot], inv.count(slot), test);
                }
            }
        }
    }

    private static int amount(String stack) {
        return Integer.parseInt(stack.substring(stack.lastIndexOf('*') + 1));
    }

    private static String modernId(String stack) {
        String key = stack.substring(0, stack.lastIndexOf('*'));
        return switch (key) {
            case "ore:oreCopper", "ic2:resource@1" -> "minecraft:copper_ore";
            case "ore:oreIron" -> "minecraft:iron_ore";
            case "ore:oreGold" -> "minecraft:gold_ore";
            case "ore:ingotCopper", "ic2:ingot@2" -> "minecraft:copper_ingot";
            case "ic2:crushed@0" -> COPPER;
            case "ic2:crushed@1" -> "ic2:crushed_gold";
            case "ic2:crushed@2" -> "ic2:crushed_iron";
            case "ic2:dust@4" -> "ic2:copper_dust";
            case "ic2:dust@7" -> "ic2:gold_dust";
            case "ic2:dust@8" -> "ic2:iron_dust";
            case "ic2:crafting@0" -> "ic2:rubber";
            case "ic2:crafting@10" -> "ic2:tin_can";
            case "ic2:misc_resource@4" -> "ic2:resin";
            case "ic2:resource@6" -> "minecraft:copper_block";
            case "minecraft:fish@0" -> "minecraft:cod";
            case "minecraft:fish@1" -> "minecraft:salmon";
            case "minecraft:cooked_fish@0" -> "minecraft:cooked_cod";
            case "minecraft:cooked_fish@1" -> "minecraft:cooked_salmon";
            case "minecraft:melon@0" -> "minecraft:melon_slice";
            case "minecraft:dye@2" -> "minecraft:green_dye";
            case "minecraft:dye@4" -> "minecraft:lapis_lazuli";
            case "minecraft:dye@15" -> "minecraft:bone_meal";
            case "minecraft:brick_block@0" -> "minecraft:bricks";
            case "minecraft:nether_brick@0" -> "minecraft:nether_bricks";
            case "minecraft:netherbrick@0" -> "minecraft:nether_brick";
            case "minecraft:stonebrick@0" -> "minecraft:stone_bricks";
            case "minecraft:stonebrick@2" -> "minecraft:cracked_stone_bricks";
            case "minecraft:hardened_clay@0" -> "minecraft:terracotta";
            case "minecraft:chorus_fruit_popped@0" -> "minecraft:popped_chorus_fruit";
            case "minecraft:snow@0" -> "minecraft:snow_block";
            case "minecraft:wool@0" -> "minecraft:white_wool";
            case "minecraft:sponge@1" -> "minecraft:wet_sponge";
            default -> key.replaceFirst("@(0|32767)$", "");
        };
    }
}
