package ic2.port.logic;

import ic2.port.config.ExperimentalConfig;
import ic2.port.logic.Recipes.Recipe;
import ic2.port.logic.Recipes.Stack;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Tick logic from IC2 Experimental. All stored energy is in whole EU, tanks are in mB. */
public final class Machine {
    public interface Slots {
        String item(int slot);
        int count(int slot);
        default boolean inTag(String item, String tag) { return false; }
        void set(int slot, String id, int count);
        /** Optional mutable tank in the canner container slot, expressed in mB. */
        default int portableAmount(int slot) { return -1; }
        default void updatePortable(int slot, int amount, boolean toOutput) { throw new UnsupportedOperationException(); }
        default MachineCanner.Transfer prepareContainer(int slot, int output, boolean filling, String fluid, int limit) {
            return MachineCanner.basicTransfer(this,slot,output,filling,fluid,limit);
        }
        default int burnTime(int slot) { return fuelTime(item(slot)); }
        /** True if the adjacent IC2 pumps can supply one bucket of water. */
        default boolean pumpWater(boolean simulate) { return false; }
        default int maxStack(String item) {
            if (item.endsWith("_bucket")) return 1;
            return switch (item) {
                case "minecraft:snowball", "minecraft:bucket" -> 16;
                case "ic2:energy_crystal", "ic2:uranium_fuel_rod", "ic2:mox_fuel_rod" -> 1;
                default -> 64;
            };
        }
    }

    private static final int PACKET = 32;
    private static final int BLAST_HEAT = 50000;
    private static final int TANK = 8000;
    private static final int[] PRODUCTS = {1, 4, 5};
    private static final int[] COILS = {0, 1, 2, 4, 5, 6, 7, 8, 9, 10};
    private static final List<String> IDS = List.of("generator", "batbox", "macerator", "compressor", "extractor",
            "electric_furnace", "canner", "metal_former", "ore_washing_plant", "centrifuge", "block_cutter",
            "recycler", "iron_furnace", "blast_furnace", "electric_heat_generator");
    static final List<String> ITEM_UPGRADES = List.of("ic2:pulling_upgrade", "ic2:ejector_upgrade",
            "ic2:advanced_pulling_upgrade", "ic2:advanced_ejector_upgrade");
    static final List<String> UPGRADES = java.util.stream.Stream.concat(java.util.stream.Stream.of(
            "ic2:overclocker_upgrade", "ic2:transformer_upgrade", "ic2:energy_storage_upgrade"), ITEM_UPGRADES.stream()).toList();
    static final List<String> FLUID_UPGRADES = List.of("ic2:fluid_pulling_upgrade","ic2:fluid_ejector_upgrade");
    private static final Map<String, Integer> BLADES = Map.of("ic2:iron_block_cutting_blade", 3,
            "ic2:steel_block_cutting_blade", 6, "ic2:diamond_block_cutting_blade", 9);
    private static final Stack SCRAP = new Stack("ic2:scrap", 1);
    // 1.12.2 furnace burn times. A generator burns fuel four times as quickly.
    private static final Map<String, Integer> FUELS = Map.of(
            "minecraft:coal", 1600, "minecraft:charcoal", 1600, "minecraft:coal_block", 16000,
            "minecraft:stick", 100, "minecraft:blaze_rod", 2400, "ic2:rubber_wood", 300, "ic2:rubber_sapling", 80);
    private final String id;
    private final int baseCost;
    private final int baseDuration;
    private final int production;
    private final MachineCanner canner;
    private final MachineExperience furnace;
    private int capacity, cost, duration, tier, operations = 1;
    private int energy, fuel, progress, sent;
    private int mode, heat, water;
    private int overclockers, transformers, storage;
    private boolean powered, heating, operating;
    private int workHeat = 5000;
    private final RecyclerPolicy recycler;

    public Machine(String id) {
        this.id = id;
        canner = id.equals("canner") ? new MachineCanner() : null;
        furnace = id.equals("electric_furnace") || id.equals("iron_furnace") ? new MachineExperience() : null;
        switch (id) {
            case "generator", "batbox", "electric_heat_generator" -> { baseCost = 0; baseDuration = 0; }
            case "macerator", "compressor", "extractor" -> { baseCost = 2; baseDuration = 300; }
            case "electric_furnace" -> { baseCost = 3; baseDuration = 100; }
            case "canner" -> { baseCost = 4; baseDuration = 200; }
            case "metal_former" -> { baseCost = 10; baseDuration = 200; }
            case "ore_washing_plant" -> { baseCost = 16; baseDuration = 500; }
            case "centrifuge" -> { baseCost = 48; baseDuration = 500; }
            case "block_cutter" -> { baseCost = 4; baseDuration = 450; }
            case "recycler" -> { baseCost = 1; baseDuration = 45; }
            case "iron_furnace" -> { baseCost = 0; baseDuration = 160; }
            case "blast_furnace" -> { baseCost = 0; baseDuration = 6000; }
            default -> throw new IllegalArgumentException("Unknown IC2 machine: " + id);
        }
        duration = baseDuration;
        cost = baseCost;
        capacity = switch (id) {
            case "generator" -> 4000;
            case "batbox" -> 40000;
            case "electric_heat_generator" -> 10000;
            default -> 2 * duration * cost;
        };
        tier = switch (id) {
            case "centrifuge" -> 2;
            case "electric_heat_generator" -> 4;
            case "blast_furnace", "iron_furnace" -> 0;
            default -> 1;
        };
        production = (int)Math.clamp(Math.round(10 * ExperimentalConfig.number("balance/energy/generator/generator", 1)), 0, 4000);
        recycler = id.equals("recycler") ? new RecyclerPolicy() : null;
    }

    public static List<String> ids() { return IDS; }
    // Registry setup precedes the first title screen and must not initialize machine recipes.
    public static Set<String> items() {
        var items = new java.util.LinkedHashSet<String>();
        try (var stream = Machine.class.getResourceAsStream("/ic2/materials.txt")) {
            items.addAll(new String(java.util.Objects.requireNonNull(stream).readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8).lines().toList());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        items.add("milk_dust");
        return java.util.Collections.unmodifiableSet(items);
    }
    public String id() { return id; }
    public int energy() { return energy; }
    public int capacity() { return capacity; }
    public int comparatorLevel() {
        if (baseCost > 0) return progress*15/duration;
        return capacity == 0 ? 0 : (int)(energy * 15L / capacity);
    }
    public int fuel() { return fuel; }
    public int progress() { return progress; }
    public int duration() { return duration; }
    public int tier() { return tier; }
    public int sinkTier() { return tier; }
    public int heat() { return heat; }
    public int workHeat() { return id.equals("blast_furnace") ? BLAST_HEAT : workHeat; }
    public boolean operating() { return operating; }
    public int water() { return water; }
    public int mode() { return mode; }
    public MachineCanner canner() { return canner; }
    public boolean isFurnace() { return furnace != null; }
    public double experience() { return furnace == null ? 0 : furnace.stored(); }
    public void restoreExperience(double amount) {
        if (furnace == null) throw new IllegalStateException("Not a furnace");
        furnace.restore(amount);
    }
    public int collectExperience() { return furnace == null ? 0 : furnace.collect(); }
    public void redstone(boolean powered) { this.powered = powered; }

    public void cycleMode() {
        if (canner != null) cannerEvent((mode+1)%4);
        if (id.equals("metal_former")) {
            mode = (mode + 1) % 3;
            progress = 0;
        }
    }

    public boolean cannerEvent(int event) {
        if (canner == null) return false;
        if (event == MachineCanner.SWAP && progress == 0) {
            canner.swap();
            return true;
        }
        if (event < MachineCanner.SOLID || event > MachineCanner.ENRICH || event == mode) return false;
        // Never finish a different recipe with the previous mode's partially paid cycle.
        progress = 0;
        mode = event;
        return true;
    }

    public void restoreExtras(int mode, int heat, int water) {
        int maxHeat = switch (id) {
            case "blast_furnace" -> BLAST_HEAT + 100;
            case "centrifuge" -> 5001;
            case "electric_heat_generator" -> 100;
            default -> 0;
        };
        if (mode < 0 || mode > (id.equals("metal_former") ? 2 : canner != null ? MachineCanner.ENRICH : 0)
                || heat < 0 || heat > maxHeat || water < 0 || water > tankCapacity())
            throw new IllegalArgumentException("Invalid additional state for " + id);
        this.mode = mode;
        this.heat = heat;
        this.water = water;
    }

    public void restore(int energy, int fuel, int progress) {
        int fuelLimit = switch (id) {
            case "generator" -> 4000;
            case "iron_furnace" -> 16000;
            default -> 0;
        };
        if (energy < 0 || energy > capacity || fuel < 0 || fuel > fuelLimit
                || progress < 0 || progress >= Math.max(1, duration)) {
            throw new IllegalArgumentException("Invalid " + id + " state: " + energy + "/" + fuel + "/" + progress);
        }
        this.energy = energy;
        this.fuel = fuel;
        this.progress = progress;
        sent = 0;
    }

    public void insertEu(int amount) {
        if (amount < 0 || amount > capacity - energy) throw new IllegalArgumentException("Invalid EU input: " + amount);
        energy += amount;
    }

    public void extractEu(int amount) {
        if (amount < 0 || amount > energy) throw new IllegalArgumentException("Invalid EU output: " + amount);
        energy -= amount;
    }

    public int[] inputSlots() {
        return switch (id) {
            case "batbox" -> new int[0];
            case "electric_heat_generator" -> COILS.clone();
            case "iron_furnace", "canner", "ore_washing_plant", "blast_furnace", "block_cutter" -> new int[]{0, 2};
            default -> new int[]{0};
        };
    }

    public int[] outputSlots() {
        return switch (id) {
            case "generator", "batbox", "electric_heat_generator" -> new int[0];
            case "ore_washing_plant" -> new int[]{1, 4, 5, 6};
            case "centrifuge" -> PRODUCTS.clone();
            case "blast_furnace" -> new int[]{1, 4, 6};
            default -> new int[]{1};
        };
    }

    public List<String> compatibleUpgrades() {
        return java.util.stream.Stream.of(UPGRADES,FLUID_UPGRADES,List.of(RedstoneInput.INVERTER))
                .flatMap(List::stream).filter(item -> accepts(7,item)).toList();
    }

    public boolean accepts(int slot, String item) {
        if (slot < 0 || slot > 10 || item.isEmpty() || item.equals("minecraft:air")) return false;
        if (id.equals("electric_heat_generator")) return slot != 3 && item.equals("ic2:coil");
        if (id.equals("blast_furnace") && slot >= 7)
            return slot < 9 && (RedstoneInput.INVERTER.equals(item) || ITEM_UPGRADES.contains(item)
                    || item.equals("ic2:fluid_pulling_upgrade"));
        if (slot >= 7 && id.equals("ore_washing_plant") && item.equals("ic2:fluid_pulling_upgrade")) return true;
        if (slot >= 7 && RedstoneInput.INVERTER.equals(item)) return id.equals("centrifuge") || id.equals("blast_furnace");
        if (canner != null) {
            if (slot == 0 || slot == 2) return canner.accepts(mode,slot,item);
            if (slot >= 7 && FLUID_UPGRADES.contains(item)) return true;
        }
        if (slot >= 7) return baseCost > 0 && UPGRADES.contains(item);
        if (slot == 2) return switch (id) {
            case "iron_furnace" -> fuelTime(item,true) > 0;
            case "block_cutter" -> BLADES.containsKey(item);
            case "ore_washing_plant" -> item.equals("minecraft:water_bucket") || item.equals("ic2:water_cell");
            case "blast_furnace" -> "ic2:air".equals(FluidContainers.CELLS.get(item));
            default -> false;
        };
        if (slot != 0) return false;
        return switch (id) {
            case "generator" -> fuelTime(item) > 0;
            case "recycler" -> !item.startsWith("ic2:") || !item.endsWith("_upgrade");
            default -> Recipes.find(id, mode, item) != null;
        };
    }

    /** Apply InvSlotUpgrade's operation length, demand and storage formulas on inventory changes. */
    public void configure(Slots slots) {
        if (baseCost == 0) return;
        int speed = 0, voltage = 0, extra = 0;
        for (int i = 7; i <= 10; i++) {
            switch (slots.item(i)) {
                case "ic2:overclocker_upgrade" -> speed += slots.count(i);
                case "ic2:transformer_upgrade" -> voltage += slots.count(i);
                case "ic2:energy_storage_upgrade" -> extra += slots.count(i);
            }
        }
        if (speed == overclockers && voltage == transformers && extra == storage) return;
        overclockers = speed;
        transformers = voltage;
        storage = extra;
        tier = (id.equals("centrifuge") ? 2 : 1) + voltage;
        double length = baseDuration * Math.pow(0.7, speed);
        // All recipes consume at least one from the single input stack.
        operations = Math.min(64, (int)Math.ceil(1 / length));
        int nextDuration = Math.max(1, (int)Math.round(length * operations));
        progress = Math.min(nextDuration - 1, (int)Math.floor((double)progress * nextDuration / duration + 0.1));
        duration = nextDuration;
        cost = (int)Math.min(Integer.MAX_VALUE, Math.round(baseCost * Math.pow(1.6, speed)));
        capacity = (int)Math.min(Integer.MAX_VALUE, baseCost * baseDuration + 10000L * extra + (long)duration * cost);
        energy = Math.min(energy, capacity);
    }

    /** Run before network transfers. A blocked output resets progress; a power cut pauses it. */
    public void tick(Slots slots) {
        sent = 0;
        operating = false;
        configure(slots);
        if (canner != null && mode != MachineCanner.SOLID) {
            processFluids(slots);
            return;
        }
        if (id.equals("compressor") && slots.count(0) == 0) {
            compressPumpWater(slots);
            return;
        }
        switch (id) {
            case "generator" -> burn(slots);
            case "batbox" -> {}
            case "electric_heat_generator" -> generateHeat(slots);
            case "recycler" -> recycle(slots);
            case "iron_furnace" -> smelt(slots);
            case "blast_furnace" -> blast(slots);
            default -> {
                Recipe recipe = ready(slots);
                if (recipe == null || id.equals("centrifuge") && heat < recipe.requirement()) {
                    progress = 0;
                } else if (energy >= cost) {
                    operating = true;
                    energy -= cost;
                    if (++progress >= duration) {
                        for (int i = 0; i < operations && recipe != null; i++) {
                            complete(slots, recipe);
                            if (i + 1 < operations) recipe = ready(slots);
                        }
                        progress = 0;
                    }
                }
                if (id.equals("ore_washing_plant")) loadFluid(slots);
                if (id.equals("centrifuge")) centrifugeHeat(ready(slots));
            }
        }
    }

    private void processFluids(Slots slots) {
        var plan = canner.plan(mode,slots);
        if (plan == null) progress = 0;
        else if (energy >= cost) {
            energy -= cost;
            if (++progress >= duration) {
                for (int i=0; i<operations && plan != null; i++) {
                    canner.complete(slots,plan);
                    if (i+1 < operations) plan = canner.plan(mode,slots);
                }
                progress = 0;
            }
        }
    }

    /** TileEntityCompressor's secondary recipe is available only with an empty ingredient slot. */
    private void compressPumpWater(Slots slots) {
        String snow = "minecraft:snowball";
        if (!fits(slots,1,snow,1) || !slots.pumpWater(true)) {
            progress = 0;
            return;
        }
        if (energy < cost) return;
        operating = true;
        energy -= cost;
        if (++progress >= duration) {
            for (int i=0; i<operations && fits(slots,1,snow,1) && slots.pumpWater(false); i++)
                slots.set(1,snow,slots.count(1)+1);
            progress = 0;
        }
    }

    public static int bladeStrength(String item) { return BLADES.getOrDefault(item,0); }

    public int cuttingRequirement(Slots slots) {
        if (!id.equals("block_cutter") || slots.count(0) == 0) return 0;
        var recipe = Recipes.find(id,0,slots.item(0));
        return recipe == null || !recipe.input().matches(slots,0) || !output(slots,recipe,false)
                ? 0 : recipe.requirement();
    }

    private Recipe ready(Slots slots) {
        if (slots.count(0) == 0) return null;
        Recipe recipe = Recipes.find(id, mode, slots.item(0), slots.item(2));
        if (recipe == null || !recipe.input().matches(slots, 0)
                || recipe.secondary() != null && !recipe.secondary().matches(slots, 2)) return null;
        if (id.equals("block_cutter") && bladeStrength(slots.item(2)) < recipe.requirement()) return null;
        if (id.equals("ore_washing_plant") && water < recipe.requirement()) return null;
        // MachineRecipeHelper.apply returns the empty container as the adjusted input.
        if (remainingContainer(recipe) != null && slots.count(0) != recipe.input().count()) return null;
        return output(slots, recipe, false) ? recipe : null;
    }

    private String remainingContainer(Recipe recipe) {
        if (!id.equals("compressor")) return null;
        return switch (recipe.input().id()) {
            case "minecraft:water_bucket" -> "minecraft:bucket";
            case "ic2:water_cell" -> "ic2:fluid_cell";
            default -> null;
        };
    }

    private void complete(Slots slots, Recipe recipe) {
        output(slots, recipe, true);
        if (furnace != null) furnace.smelt(recipe.outputs().getFirst());
        String container = remainingContainer(recipe);
        if (container == null) consume(slots, 0, recipe.input().count());
        else slots.set(0,container,1);
        if (recipe.secondary() != null) consume(slots, 2, recipe.secondary().count());
        if (id.equals("ore_washing_plant")) water -= recipe.requirement();
    }

    private static boolean fits(Slots slots, int slot, String item, int count) {
        return (slots.count(slot) == 0 || item.equals(slots.item(slot)))
                && slots.maxStack(item) - slots.count(slot) >= count;
    }

    /** Simulate the whole operation first. A 112-item output takes more than one slot. */
    private boolean output(Slots slots, Recipe recipe, boolean commit) {
        int size = switch (id) {
            case "centrifuge", "ore_washing_plant" -> 3;
            case "blast_furnace" -> 2;
            default -> 1;
        };
        if (size == 1) {
            Stack stack = recipe.outputs().getFirst();
            if (recipe.outputs().size() != 1 || !fits(slots, 1, stack.id(), stack.count())) return false;
            if (commit) slots.set(1, stack.id(), slots.count(1) + stack.count());
            return true;
        }
        String[] names = new String[size];
        int[] counts = new int[size];
        for (int i = 0; i < size; i++) {
            names[i] = slots.item(PRODUCTS[i]);
            counts[i] = slots.count(PRODUCTS[i]);
        }
        for (Stack stack : recipe.outputs()) {
            int left = stack.count();
            for (int pass = 0; pass < 2 && left > 0; pass++) {
                for (int i = 0; i < size && left > 0; i++) {
                    if (pass == 0 ? !names[i].equals(stack.id()) : counts[i] != 0) continue;
                    int moved = Math.min(left, slots.maxStack(stack.id()) - counts[i]);
                    names[i] = stack.id();
                    counts[i] += moved;
                    left -= moved;
                }
            }
            if (left > 0) return false;
        }
        if (commit) for (int i = 0; i < size; i++) {
            if (counts[i] != slots.count(PRODUCTS[i])) slots.set(PRODUCTS[i], names[i], counts[i]);
        }
        return true;
    }

    private void centrifugeHeat(Recipe recipe) {
        if (energy > 0 && (powered || recipe != null)) {
            int target = powered ? 5000 : Math.min(5000, recipe.requirement());
            workHeat = target;
            if (!powered) heat = Math.min(heat, target);
            if (heat <= target) {
                heat++;
                energy--;
                return;
            }
        }
        if (heat > 0) heat--;
    }

    public int requestedHeat(Slots slots) {
        return id.equals("blast_furnace") && heat <= BLAST_HEAT && (slots.count(0) > 0 || progress > 0 || powered)
                ? BLAST_HEAT + 100 - heat : 0;
    }

    public void addHeat(int amount) {
        if (!id.equals("blast_furnace") || amount < 0 || amount > BLAST_HEAT + 100 - heat)
            throw new IllegalArgumentException("Invalid blast furnace heat input " + amount);
        heat += amount;
        if (amount > 0) heating = true;
    }

    public int coilCapacity(Slots slots) {
        int limit = 0;
        for (int i : COILS) if (slots.item(i).equals("ic2:coil")) limit += 10;
        return limit;
    }

    private void generateHeat(Slots slots) {
        int limit = coilCapacity(slots);
        double multiplier = ExperimentalConfig.number("balance/energy/heatgenerator/electric", 1);
        if (multiplier <= 0 || heat >= limit) return;
        int gain = Math.min(limit - heat, (int)(energy / multiplier));
        gain = Math.min(gain, (int)(energy * multiplier));
        if (gain > 0) {
            energy -= (int)Math.ceil(gain / multiplier);
            heat += gain;
        }
    }

    public int drawHeat(int amount) {
        if (!id.equals("electric_heat_generator") || amount <= 0) return 0;
        int taken = Math.min(heat, amount);
        heat -= taken;
        return taken;
    }

    private void blast(Slots slots) {
        if (!heating && heat > 0) heat--;
        heating = false;
        Recipe recipe = ready(slots);
        operating = recipe != null && heat >= BLAST_HEAT;
        if (recipe == null) progress = 0;
        else if (heat >= BLAST_HEAT && water >= recipe.requirement()) {
            water -= recipe.requirement();
            if (++progress >= duration) {
                complete(slots, recipe);
                progress = 0;
            }
        }
        loadFluid(slots);
    }

    private int tankCapacity() {
        return id.equals("blast_furnace") || id.equals("ore_washing_plant") ? TANK : 0;
    }

    public int fillTank(int amount, boolean simulate) {
        int accepted = Math.clamp(amount, 0, tankCapacity() - water);
        if (!simulate) water += accepted;
        return accepted;
    }

    private void loadFluid(Slots slots) {
        if (water >= TANK || slots.count(2)==0) return;
        String fluid = id.equals("blast_furnace") ? "ic2:air" : "minecraft:water";
        var action = slots.prepareContainer(2,6,false,fluid,TANK-water);
        if (action != null) {
            action.apply().run();
            water += action.volume();
        }
    }

    private boolean scrapEligible(Slots slots) {
        return recycler.eligible(slots.item(0),slots::inTag);
    }

    private boolean recyclable(Slots slots) {
        return slots.count(0) > 0 && accepts(0, slots.item(0))
                && (!scrapEligible(slots) || fits(slots, 1, SCRAP.id(), 1));
    }

    private void recycle(Slots slots) {
        if (!recyclable(slots)) progress = 0;
        else if (energy >= cost) {
            energy -= cost;
            if (++progress >= duration) {
                for (int i = 0; i < operations && recyclable(slots); i++) {
                    if (scrapEligible(slots) && ThreadLocalRandom.current().nextInt(8) == 0)
                        slots.set(1, SCRAP.id(), slots.count(1) + 1);
                    consume(slots, 0, 1);
                }
                progress = 0;
            }
        }
    }

    private static final Set<String> WOODS = Set.of("oak", "dark_oak", "spruce", "birch", "acacia", "jungle",
            "mangrove", "cherry", "pale_oak", "bamboo");
    private static final Set<String> COLORS = Set.of("white","orange","magenta","light_blue","yellow","lime",
            "pink","gray","light_gray","cyan","purple","blue","brown","green","red","black");

    /** IC2 2.8.222 ItemInfo rates in furnace ticks. Generators and solid heaters reject lava. */
    public static int fuelTime(String id) {
        return fuelTime(id,false);
    }

    public static int fuelTime(String id, boolean allowLava) {
        int regular = FUELS.getOrDefault(id,0);
        if (regular > 0) return regular;
        switch (id) {
            case "minecraft:lava_bucket", "ic2:lava_cell": return allowLava ? 2000 : 0;
            case "ic2:coke": return 3200;
            case "ic2:wood_scaffold", "ic2:reinforced_wood_scaffold": return 300;
            case "ic2:scrap", "ic2:scrap_box":
                if (!ExperimentalConfig.flag("misc/allowBurningScrap",true)) return 0;
                return id.equals("ic2:scrap") ? 350 : 3150;
            case "minecraft:cactus", "minecraft:sugar_cane": return 50;
            case "minecraft:bowl": return 100;
            case "minecraft:wooden_hoe", "minecraft:wooden_pickaxe", "minecraft:wooden_axe",
                 "minecraft:wooden_sword", "minecraft:wooden_shovel": return 200;
            case "minecraft:ladder", "minecraft:bow", "minecraft:chest", "minecraft:trapped_chest",
                 "minecraft:bookshelf", "minecraft:fishing_rod", "minecraft:crafting_table", "minecraft:jukebox",
                 "minecraft:note_block", "minecraft:daylight_detector": return 300;
        }
        if (!id.startsWith("minecraft:")) return 0;
        String name = id.substring("minecraft:".length());
        if (name.startsWith("stripped_")) name = name.substring(9);
        for (String wood : WOODS) if (name.startsWith(wood + "_")) {
            return switch (name.substring(wood.length()+1)) {
                case "log", "wood", "planks", "fence", "fence_gate", "pressure_plate", "trapdoor", "stairs" -> 300;
                case "sapling", "button" -> 100;
                case "boat", "raft" -> 400;
                case "slab" -> 150;
                case "door", "sign" -> 200;
                default -> 0;
            };
        }
        int split = name.lastIndexOf('_');
        if (split > 0 && COLORS.contains(name.substring(0,split))) return switch (name.substring(split+1)) {
            case "wool" -> 100;
            case "carpet" -> 67;
            case "banner" -> 300;
            default -> 0;
        };
        return 0;
    }

    public static String fuelReturn(String id) {
        return switch (id) {
            case "ic2:lava_cell" -> "ic2:fluid_cell";
            case "minecraft:lava_bucket" -> "minecraft:bucket";
            case "ic2:filled_fuel_can" -> "ic2:empty_fuel_can";
            default -> "";
        };
    }

    private static int takeFuel(Slots slots, int slot, boolean allowLava) {
        String id = slots.item(slot);
        String remainder = fuelReturn(id);
        // InvSlotConsumable leaves a stack alone when there is no space for the empty container.
        if (!remainder.isEmpty() && slots.count(slot) != 1) return 0;
        int ticks = id.equals("ic2:filled_fuel_can") ? slots.burnTime(slot) : fuelTime(id,allowLava);
        if (ticks <= 0 || ticks > 16000 || !allowLava && ticks < 4) return 0;
        if (remainder.isEmpty()) consume(slots,slot,1);
        else slots.set(slot,remainder,1);
        return ticks;
    }

    private void smelt(Slots slots) {
        Recipe recipe = ready(slots);
        if (fuel == 0 && recipe != null && slots.count(2) > 0) {
            fuel = takeFuel(slots,2,true);
        }
        if (fuel == 0 || recipe == null) progress = 0;
        else if (++progress >= duration) {
            complete(slots, recipe);
            progress = 0;
        }
        if (fuel > 0) fuel--;
    }

    private void burn(Slots slots) {
        if (production == 0) return;
        if (fuel == 0 && capacity - energy >= production && slots.count(0) > 0) {
            fuel = takeFuel(slots,0,false) / 4;
        }
        if (fuel > 0) {
            energy = Math.min(capacity, energy + production);
            fuel--;
        }
    }

    static void consume(Slots slots, int slot, int amount) {
        int left = slots.count(slot) - amount;
        slots.set(slot, left == 0 ? "minecraft:air" : slots.item(slot), left);
    }

    public int transferTo(Machine sink, int max) {
        if (sink == this || sink.id.equals("generator") || (!id.equals("generator") && !id.equals("batbox")) || max <= 0) return 0;
        if (id.equals("batbox") && sent == 0 && energy < PACKET) return 0;
        int moved = Math.min(Math.min(max, PACKET - sent), Math.min(energy, sink.capacity - sink.energy));
        sink.energy += moved;
        energy -= moved;
        sent += moved;
        return moved;
    }
}
