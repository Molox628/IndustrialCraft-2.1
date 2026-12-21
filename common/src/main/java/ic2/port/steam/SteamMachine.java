package ic2.port.steam;

import ic2.api.transport.FluidPort;
import ic2.port.config.ExperimentalConfig;
import ic2.port.transport.Reservoir;
import java.util.Locale;
import java.util.random.RandomGenerator;

/** Standalone machine state. Adjacent outputs are resolved synchronously before deciding whether to vent. */
public final class SteamMachine implements FluidPort {
    public static final String STEAM = "ic2:steam", HOT = "ic2:superheated_steam", DISTILLED = "ic2:distilled_water",
            WATER = "minecraft:water", BIOMASS = "ic2:biomass", BIOGAS = "ic2:biogas";
    public enum Type {
        STEAM_GENERATOR(10000, 0), STEAM_KINETIC_GENERATOR(21000, 1000), CONDENSER(100000, 1000),
        STEAM_REPRESSURIZER(10000, 10000), SOLAR_DISTILLER(10000, 10000), FLUID_HEAT_GENERATOR(10000, 0),
        SEMIFLUID_GENERATOR(10000, 0), FERMENTER(10000, 2000);
        final int input, output;
        Type(int input, int output) { this.input = input; this.output = output; }
        public String id() { return name().toLowerCase(Locale.ROOT); }
    }

    @FunctionalInterface
    public interface Distributor {
        int send(String fluid, int amount, boolean cascading);
    }

    public final Type type;
    public final Reservoir input, output;
    public final Boiler boiler = new Boiler();
    int energy, heat, progress, timer, fuel, rate, kinetic, wear;
    boolean venting, active, throttled, blockedByWater;
    int explosion;
    String emitted = "";

    public SteamMachine(Type type) {
        this.type = type;
        input = new Reservoir(type.input);
        output = new Reservoir(Math.max(1, type.output));
    }
    private static int option(String key, int defaultValue) {
        return Math.clamp((int) ExperimentalConfig.number("balance/" + key, defaultValue), 1, 1_000_000_000);
    }
    public static int turbineLife() { return option("SteamKineticGenerator/rotorlivetime", 86400); }
    public static int maxScale() { return option("steamgenerator/calcification/maxcalcification", 100000); }
    public static int fertilizerInterval() { return option("fermenter/biomass_per_fertilizier", 500); }
    public static int ambient(float temperature) { return temperature > 1f ? 45 : temperature < .2f ? 0 : 25; }
    public static int distillationInterval(int ambient) { return ambient == 45 ? 36 : ambient == 0 ? 144 : 72; }
    public boolean accepts(String id) { return accepts(type,id); }
    public static boolean accepts(Type type,String id) {
        if (id == null || id.isBlank()) return false;
        return switch (type) {
            case STEAM_GENERATOR -> WATER.equals(id) || DISTILLED.equals(id);
            case STEAM_KINETIC_GENERATOR, CONDENSER, STEAM_REPRESSURIZER -> HOT.equals(id) || STEAM.equals(id);
            case SOLAR_DISTILLER -> WATER.equals(id);
            case FERMENTER -> BIOMASS.equals(id);
            case SEMIFLUID_GENERATOR, FLUID_HEAT_GENERATOR -> {
                // Experimental registers external "biomass", distinct from its own "ic2biomass".
                // Existing 26.4 tanks may finish a saved IC2 biomass charge, but cannot refill it.
                Fuel f = Fuel.forFluid(id);
                yield !BIOMASS.equals(id) && f != null && f.enabled() && (type == Type.SEMIFLUID_GENERATOR || f.hu > 0);
            }
        };
    }
    /** Keep saves from pre-filter versions without letting unrelated fluids enter a recipe. */
    void restoreTanks(String in,int amount,String out,int stored) {
        boolean known=accepts(in) || (type==Type.SEMIFLUID_GENERATOR || type==Type.FLUID_HEAT_GENERATOR)
                && Fuel.forFluid(in)!=null;
        input.restore(in,known ? Math.clamp(amount,0,type.input) : 0);
        String result = switch (type) {
            case CONDENSER, SOLAR_DISTILLER -> DISTILLED;
            case STEAM_KINETIC_GENERATOR -> WATER.equals(out) ? WATER : DISTILLED;
            case FERMENTER -> BIOGAS;
            case STEAM_REPRESSURIZER -> externalSteam(out) ? out : "";
            default -> "";
        };
        output.restore(out,result.equals(out) ? Math.clamp(stored,0,type.output) : 0);
    }
    @Override public long fill(String fluid, long amount, boolean simulate) {
        // The turbine's condensate tank is bidirectional. Water goes there, never into steam.
        if (type == Type.STEAM_KINETIC_GENERATOR && (WATER.equals(fluid) || DISTILLED.equals(fluid)))
            return output.fill(fluid, amount, simulate);
        return accepts(fluid) ? input.fill(fluid, amount, simulate) : 0;
    }
    @Override public long drain(String fluid, long amount, boolean simulate) {
        return output.drain(fluid, amount, simulate);
    }
    @Override public String fluidId() { return output.fluidId(); }

    public int heatDemand() {
        return switch (type) {
            case STEAM_GENERATOR -> boiler.scale() >= maxScale() ? 0 : Boiler.MAX_HU;
            case STEAM_REPRESSURIZER -> heat < input.amount() / 10 ? input.amount() / 10 : 0;
            case FERMENTER -> canFerment() ? 100 : 0;
            default -> 0;
        };
    }

    public void boil(int received, int ambient, Distributor distributor, RandomGenerator random) {
        explosion = 0;
        venting = false;
        if (boiler.scale() >= maxScale()) received = 0;
        String liquid = input.fluidId();
        var result = boiler.tick(received, ambient, liquid, input.amount());
        active = received > 0;
        if (result.overheated()) { explosion = 10; return; }
        rate = result.emitted();
        emitted = result.fluid();
        input.drain(liquid, result.consumed(), false);
        if (rate == 0) return;
        int transferred = Math.clamp(distributor.send(emitted, rate, false), 0, rate);
        if (emitted.equals(liquid)) input.drain(liquid, transferred, false);
        else if (transferred < rate) {
            venting = true;
            if (random.nextInt(10) == 0) explosion = 1;
            else input.fill(liquid, (rate - transferred) / 100, false);
        }
    }

    public void turbine(boolean installed, Distributor distributor, RandomGenerator random) {
        wear = kinetic = explosion = 0;
        active = false;
        if (output.amount() < output.capacity) blockedByWater = false;
        if (!installed || input.amount() == 0 || blockedByWater) return;
        boolean hot = HOT.equals(input.fluidId());
        int amount = (int) input.drain(input.fluidId(), input.amount(), false);
        active = true;
        int condensed = hot ? 0 : amount / 10;
        progress = Math.clamp((long)progress + condensed, 0, Integer.MAX_VALUE);
        int exhausted = amount - condensed;
        venting = distributor.send(STEAM, exhausted, hot) < exhausted;
        if (venting && random.nextInt(10) == 0) explosion = 1;
        throttled = output.amount() > 0;
        float throttle = 1f - (float)output.amount() / output.capacity;
        float multiplier = (float) ExperimentalConfig.number("balance/energy/kineticgenerator/steam", 1);
        kinetic = Math.max(0, (int) (amount * (hot ? 4 : 2) * throttle * multiplier));
        // The last free mB can still condense normally. Only a failed transfer stalls
        // the next cycle, and the accumulated condensate must survive the stall.
        if (progress >= 100) {
            if (output.fill(DISTILLED, 1, false) == 1) progress -= 100;
            else blockedByWater = true;
        }
        if (timer++ >= 20) {
            if (kinetic > 0) wear = hot ? 1 : 2;
            timer = 0;
        }
    }
    public int takeKinetic(int requested, boolean simulate) {
        int taken = Math.clamp(requested, 0, kinetic);
        if (!simulate) kinetic -= taken;
        return taken;
    }
    public void condense(int vents) {
        active = input.amount() > 0;
        if (output.capacity - output.amount() < 100) return;
        if (progress >= 10000) {
            output.fill(DISTILLED, 100, false);
            progress -= 10000;
        }
        if (!active || energy < 2 * vents) return;
        energy -= 2 * vents;
        progress += (int) input.drain(input.fluidId(), 100 + vents * 100L, false);
    }
    public void distill(boolean bright) {
        active = bright && input.amount() > 0 && output.amount() < output.capacity;
        if (!active) return;
        input.drain(WATER, 1, false);
        output.fill(DISTILLED, 1, false);
    }
    static boolean externalSteam(String id) {
        return id!=null && id.indexOf(':')>0 && id.endsWith(":steam") && !id.equals(STEAM);
    }
    public void repressurize(int received) { repressurize(received,"c:steam"); }
    void repressurize(int received,String external) {
        active=false;
        if (!externalSteam(external) || output.amount()>0 && !external.equals(output.fluidId())) return;
        heat += received;
        int amount = HOT.equals(input.fluidId()) ? option("steamRepressurizer/steamPerSuperSteam", 32)
                : option("steamRepressurizer/steamPerSteam", 16);
        int runs = Math.min(heat, Math.min(input.amount() / 10, (output.capacity - output.amount()) / amount));
        active = runs > 0;
        if (!active) return;
        heat -= runs;
        input.drain(input.fluidId(), runs * 10L, false);
        output.fill(external, runs * amount, false);
    }
    private boolean canFerment() {
        return input.amount() >= option("fermenter/need_amount_biomass_per_run", 20)
                && output.capacity - output.amount() >= option("fermenter/output_amount_biogas_per_run", 400);
    }
    public static int fermentationHeat() { return option("fermenter/hU_per_run",4000); }
    public int thermalOutput() {
        var fuel=Fuel.forFluid(input.fluidId());
        return fuel==null ? 0 : fuel.thermalOutput();
    }
    public void ferment(int received) {
        active = received > 0 && canFerment();
        if (!active) return;
        heat += received;
        int required = fermentationHeat();
        if (heat < required) return;
        heat -= required;
        int amount = option("fermenter/need_amount_biomass_per_run", 20);
        input.drain(BIOMASS, amount, false);
        output.fill(BIOGAS, option("fermenter/output_amount_biogas_per_run", 400), false);
        progress += amount;
    }

    private record Fuel(String key, int euMb, int euTick, int mbSecond, int hu) {
        static Fuel forFluid(String id) {
            return switch (id) {
                case "c:biomass", BIOMASS -> new Fuel("Biomass", 8, 8, 20, 16);
                case BIOGAS -> new Fuel("Biogas", 32, 16, 10, 32);
                case "c:oil", "ic2:oil" -> new Fuel("Oil", 16, 8, 10, 32);
                case "c:fuel", "ic2:fuel" -> new Fuel("Fuel", 128, 32, 5, 768);
                case "c:ethanol", "ic2:bioethanol" -> new Fuel("Bioethanol", 128, 32, 10, 32);
                case "ic2:creosote" -> new Fuel("Creosote", 3, 8, 0, 0);
                default -> null;
            };
        }
        boolean enabled() {
            return key.equals("Creosote") || ExperimentalConfig.number("balance/energy/generator/semiFluid"+key,1)>0;
        }
        int thermalOutput() {
            return Math.max(0, Math.round(hu * (float) ExperimentalConfig.number("balance/energy/heatgenerator/semiFluid" + key, 1)));
        }
        int burnTicks(int amount) {
            // Experimental debits a whole second at once. A final short batch used to
            // produce the same free remainder as a full one. Keep the full HU/t rate
            // but shorten that last debit cycle. All fuel rates divide 20 exactly.
            return mbSecond == 0 ? 0 : Math.min(20, amount * 20 / mbSecond);
        }
    }
    public void generateHeat() {
        var f = Fuel.forFluid(input.fluidId());
        int output = f == null ? 0 : f.thermalOutput();
        active = f != null && input.amount() > 0 && heat < output;
        if (!active) return;
        int ticks = f.burnTicks(input.amount());
        // Old saves may have gone past the last paid tick of an undersized batch.
        if (timer < ticks) {
            heat = Math.clamp((long)heat + output,0,Integer.MAX_VALUE);
            timer++;
        } else active = false;
        if (timer >= ticks) {
            input.drain(input.fluidId(), f.mbSecond, false);
            timer = 0;
        }
    }
    public void generateEu() {
        var f = Fuel.forFluid(input.fluidId());
        if (f != null && fuel < f.euTick && 32000 - energy >= f.euTick) {
            int amount = Math.min(input.amount(), Math.ceilDiv(f.euTick, f.euMb));
            input.drain(input.fluidId(), amount, false);
            rate = f.euTick;
            fuel += amount * f.euMb;
        }
        int added = Math.min(32000 - energy, Math.min(fuel, rate));
        active = added > 0;
        energy += added;
        fuel -= added;
    }
}
