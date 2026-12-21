package ic2.port.steam;

/** IC2 Steam Generator. Arithmetic is intentionally float, including the two temperature tolerances. */
public final class Boiler {
    public static final int MAX_HU = 1200;
    private static final float HEAT_PER_HU = .0005f;
    private float temperature;
    private int pressure, flow, scale;

    public int pressure() { return pressure; }
    public int flow() { return flow; }
    public int scale() { return scale; }
    public float temperature() { return temperature; }
    public void pressure(int value) { pressure = Math.clamp(value, 0, 300); }
    public void flow(int value) { flow = Math.clamp(value, 0, 1000); }
    public void restore(float degrees, int pressure, int flow, int scale) {
        temperature = Float.isFinite(degrees) ? Math.clamp(degrees, 0, 501) : 0;
        pressure(pressure);
        flow(flow);
        this.scale = Math.max(0, scale);
    }
    public float target() { return 100f + pressure / 220f * 100f * 2.74f; }
    public float huPerMb() { return 100f + pressure / 220f * 100f; }

    public record Result(int consumed, String fluid, int emitted, boolean overheated) {}
    private Result result(int consumed, String fluid, int emitted) {
        return new Result(consumed, fluid, emitted, temperature > 500f);
    }

    /** During zero-pressure warmup unchanged water only leaves the tank when accepted downstream. */
    public Result tick(int heat, float ambient, String input, int stored) {
        if (heat < 0 || heat > MAX_HU) throw new IllegalArgumentException("Heat outside input range");
        temperature = Math.max(ambient, temperature);
        if (heat == 0) {
            temperature = Math.max(ambient, temperature - .01f);
            return new Result(0, "", 0, false);
        }
        int maximum = Math.min(flow, stored);
        if (maximum <= 0) {
            temperature += heat * HEAT_PER_HU;
            return result(0, "", 0);
        }
        float diff = target() - temperature;
        float remaining = heat;
        if (diff > .0001f) {
            int needed = (int) Math.ceil(diff / HEAT_PER_HU);
            temperature += Math.min(heat, needed) * HEAT_PER_HU;
            if (heat <= needed) {
                if (pressure == 0 && temperature < 99.9999f) return result(0, input, maximum);
                return result(0, "", 0);
            }
            remaining -= needed;
            diff = target() - temperature;
        }
        float storedHeat = Math.min(-diff / HEAT_PER_HU, MAX_HU - heat);
        int evaporated = Math.min(maximum, (int) ((remaining + storedHeat) / huPerMb()));
        int consumed = evaporated;
        remaining -= evaporated * huPerMb();
        if (remaining < 0) {
            temperature = Math.max(ambient, temperature + remaining * HEAT_PER_HU);
            diff = target() - temperature;
        }
        if (diff <= -.1001f) {
            int cooling = Math.min(20, Math.min(maximum, (int) (-diff / .1f)));
            temperature = Math.max(ambient, temperature - cooling * .1f);
            consumed = Math.max(consumed, cooling);
        }
        if (remaining > 0) temperature += remaining * HEAT_PER_HU;
        if (consumed <= 0) return result(0, "", 0);
        if (!SteamMachine.DISTILLED.equals(input)) scale = Math.clamp((long)scale + consumed,0,Integer.MAX_VALUE);
        if (evaporated == 0) return result(consumed, "", 0);
        return result(consumed, temperature >= 373.9999f ? SteamMachine.HOT : SteamMachine.STEAM, evaporated * 100);
    }
}
