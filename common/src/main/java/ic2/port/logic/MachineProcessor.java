package ic2.port.logic;

import ic2.port.transport.Reservoir;
import java.util.List;
import java.util.Set;

/**
 * Backing model for the three machines in the processing block entity type.
 * Existing worlds keep 0/2 as inputs, 1/3 as outputs, 4 as discharge and 5..8 as upgrades.
 */
public final class MachineProcessor {
    public static final String INDUCTION = "induction_furnace", SOLID = "solid_canner", BOTTLER = "fluid_bottler";
    public static final int MAX_HEAT = 10000, SMELT = 4000;
    private static final Set<String> SOLID_CONTAINERS = Set.of("ic2:tin_can","ic2:fuel_rod");
    private final String name;
    private final Reservoir tank;
    private int energy, heat, progress, capacity, tier, duration, demand, operations;

    public MachineProcessor(String name) {
        if (!supports(name)) throw new IllegalArgumentException("Unknown IC2 processor " + name);
        this.name = name;
        tank = name.equals(BOTTLER) ? new Reservoir(MachineCanner.CAPACITY) : null;
        configure(0,0,0);
    }

    public static boolean supports(String name) {
        return INDUCTION.equals(name) || SOLID.equals(name) || BOTTLER.equals(name);
    }
    public String name() { return name; }
    public int energy() { return energy; }
    public int capacity() { return capacity; }
    public int progress() { return progress; }
    public int duration() { return duration; }
    public int heat() { return heat; }
    public int tier() { return tier; }
    public boolean induction() { return name.equals(INDUCTION); }
    public int comparator() { return induction() ? heat*15/MAX_HEAT : progress*15/duration; }
    public Reservoir tank() { return tank; }

    public void insertEu(int amount) {
        if (amount < 0 || amount > capacity-energy) throw new IllegalArgumentException("Invalid processor EU input");
        energy += amount;
    }

    public void restore(int energy, int heat, int progress, String fluid, int amount) {
        this.energy = Math.clamp(energy,0,capacity);
        this.heat = induction() ? Math.clamp(heat,0,MAX_HEAT) : 0;
        this.progress = Math.clamp(progress,0,induction() ? SMELT-1+MAX_HEAT/30 : duration-1);
        if (tank != null) {
            int level = MachineCanner.valid(fluid) ? Math.clamp(amount,0,tank.capacity) : 0;
            tank.restore(fluid,level);
        }
    }

    public static List<String> upgrades(String name) {
        if (name.equals(INDUCTION))
            return java.util.stream.Stream.concat(Machine.ITEM_UPGRADES.stream(),
                    java.util.stream.Stream.of(RedstoneInput.INVERTER)).toList();
        if (name.equals(BOTTLER))
            return java.util.stream.Stream.concat(Machine.UPGRADES.stream(),Machine.FLUID_UPGRADES.stream()).toList();
        return Machine.UPGRADES;
    }

    public static boolean solid(Recipes.Recipe recipe) {
        return recipe != null && recipe.machine().equals("canner") && recipe.secondary() != null
                && SOLID_CONTAINERS.contains(recipe.secondary().id());
    }

    /** Slot 4 has a separate game-side check against the portable energy API. */
    public static boolean accepts(String name, int slot, String item, String partner, String fluid, int amount) {
        if (item.isEmpty() || item.equals("minecraft:air")) return false;
        if (slot >= 5) return slot < (name.equals(INDUCTION) ? 7 : 9) && upgrades(name).contains(item);
        if (slot != 0 && slot != 2) return false;
        if (name.equals(INDUCTION)) return Recipes.find("electric_furnace",0,item) != null;
        if (name.equals(SOLID)) {
            if (partner.isEmpty()) return slot == 2 ? SOLID_CONTAINERS.contains(item) : solid(Recipes.find("canner",0,item));
            return solid(Recipes.find("canner",0,slot == 0 ? item : partner,slot == 2 ? item : partner));
        }
        if (!name.equals(BOTTLER)) return false;
        var portable = MachineCanner.PORTABLES.get(item);
        if (portable != null) return (fluid.isEmpty() || fluid.equals(portable.fluid()))
                && MachineCanner.acceptsPortable(slot == 0 ? MachineCanner.EMPTY : MachineCanner.FILL,item,amount);
        if (slot == 0) {
            var contained = FluidContainers.CELLS.get(item);
            return contained != null && (fluid.isEmpty() || contained.equals(fluid));
        }
        return fluid.isEmpty() ? item.equals("minecraft:bucket") || item.equals("ic2:fluid_cell")
                : !FluidContainers.fill(item,fluid).isEmpty();
    }

    public void configure(Machine.Slots slots) {
        if (induction()) return;
        int speed = 0, extra = 0, voltage = 0;
        for (int i=5; i<=8; i++) {
            switch (slots.item(i)) {
                case "ic2:overclocker_upgrade" -> speed += slots.count(i);
                case "ic2:transformer_upgrade" -> voltage += slots.count(i);
                case "ic2:energy_storage_upgrade" -> extra += slots.count(i);
            }
        }
        configure(speed,extra,voltage);
    }

    private void configure(int speed, int extra, int voltage) {
        if (induction()) {
            capacity = 10000;
            tier = 2;
            duration = SMELT;
            return;
        }
        tier = Math.min(13,1+voltage);
        int base = tank == null ? 200 : 100;
        double length = base * Math.pow(0.7,speed);
        operations = Math.min(64,(int)Math.ceil(1/length));
        int next = Math.max(1,(int)Math.round(operations*length));
        if (duration > 0 && next != duration)
            progress = Math.min(next-1,(int)(progress*(double)next/duration+0.1));
        duration = next;
        demand = (int)Math.min(Integer.MAX_VALUE,Math.round(2*Math.pow(1.6,speed)));
        capacity = (int)Math.min(Integer.MAX_VALUE,2L*base + 10000L*extra + (long)demand*duration);
        energy = Math.min(energy,capacity);
    }

    /** Run after configuration and battery transfer. Returns the block's active state. */
    public boolean tick(Machine.Slots slots, boolean powered, boolean wasActive) {
        if (induction()) return heat(slots,powered,wasActive);
        if (!operate(slots,0,false)) {
            progress = 0;
            return false;
        }
        if (energy < demand) return false;
        energy -= demand;
        if (++progress >= duration) {
            for (int i=0; i<operations; i++) if (!operate(slots,0,true)) break;
            progress = 0;
        }
        return true;
    }

    private boolean heat(Machine.Slots slots, boolean powered, boolean active) {
        if (heat == 0) active = false;
        // Both outputs commit together at the beginning of the tick after reaching 4000.
        if (progress >= SMELT) {
            operate(slots,0,true);
            operate(slots,2,true);
            progress = 0;
            active = false;
        }
        boolean ready = operate(slots,0,false) || operate(slots,2,false);
        if ((ready || powered) && energy >= 1) {
            energy--;
            heat = Math.min(heat+1,MAX_HEAT);
            active = true;
        } else heat = Math.max(0,heat-4);
        if (!ready) {
            if (progress != 0) active = false;
            progress = 0;
        } else if (energy >= 15) {
            energy -= 15;
            progress += heat/30;
            active = true;
        } else if (progress != 0) active = false;
        return active;
    }

    private boolean operate(Machine.Slots slots, int slot, boolean commit) {
        if (tank != null) return MachineCanner.bottle(slots,tank,commit);
        if (slots.count(slot) == 0) return false;
        var recipe = induction() ? Recipes.find("electric_furnace",0,slots.item(slot))
                : Recipes.find("canner",0,slots.item(0),slots.item(2));
        if (recipe == null || !recipe.input().matches(slots,slot) || recipe.outputs().size() != 1
                || !induction() && (!solid(recipe) || !recipe.secondary().matches(slots,2))) return false;
        var product = recipe.outputs().getFirst();
        int out = slot+1;
        if (slots.count(out) > 0 && !product.id().equals(slots.item(out))
                || slots.maxStack(product.id()) - slots.count(out) < product.count()) return false;
        if (commit) {
            Machine.consume(slots,slot,recipe.input().count());
            if (!induction()) Machine.consume(slots,2,recipe.secondary().count());
            slots.set(out,product.id(),slots.count(out)+product.count());
        }
        return true;
    }
}
