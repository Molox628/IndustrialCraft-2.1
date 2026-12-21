package ic2.port.generation;

import ic2.port.config.ExperimentalConfig;
import java.util.Locale;

public enum Generation {
    SOLAR_GENERATOR(2), WATER_GENERATOR(4), WIND_GENERATOR(32), GEO_GENERATOR(2400),
    RT_GENERATOR(20000), RT_HEAT_GENERATOR(0), SOLID_HEAT_GENERATOR(0),
    STIRLING_GENERATOR(512), KINETIC_GENERATOR(512), ELECTRIC_KINETIC_GENERATOR(10000),
    STIRLING_KINETIC_GENERATOR(0), MANUAL_KINETIC_GENERATOR(0), CREATIVE_GENERATOR(8192);

    public final int capacity;
    Generation(int capacity) { this.capacity = capacity; }
    public String id() { return name().toLowerCase(Locale.ROOT); }
    public boolean electric() { return capacity > 0; }
    public boolean rotor() { return id().endsWith("_kinetic_generator"); }
    public double multiplier(String key) {
        String group = rotor() ? "kineticgenerator" : electric() ? "generator" : "heatgenerator";
        return Math.max(0, ExperimentalConfig.number("balance/energy/" + group + "/" + key, 1));
    }
    public int isotope(int rods) {
        if (rods < 0 || rods > 6) throw new IllegalArgumentException("Invalid pellet count");
        if (rods == 0) return 0;
        return (int)((1 << (rods-1)) * (electric() ? 1 : 2) * multiplier("radioisotope"));
    }
    public int crank(int stored, int clicks, int nutrition) {
        if (nutrition <= 6 || clicks >= 10) return stored;
        return Math.clamp(stored + 400L * Math.round(multiplier("manual")), 0, 1000);
    }
    /** WindSim's cubic has zeros at 0 and 1.125*height and a stationary peak at (sea+height)/2. */
    public static double windFactor(double y, double sea, double height) {
        double peak = (sea + height) / 2;
        double end = height * 1.125;
        double base = peak * (end - peak);
        double slope = (end - 2*peak) / base;
        return Math.max(0, y * (end-y) / base * (1 - slope*(y-peak)));
    }
    public static int waterYield(int surrounding, int ticks) {
        return Math.clamp(surrounding,0,26) * ticks / 100;
    }
    public static int motorOutput(int storedKU, int motorSlots, int request) {
        return Math.clamp(request, 0, Math.min(Math.max(0, storedKU), Math.clamp(motorSlots,0,10)*100));
    }
}
