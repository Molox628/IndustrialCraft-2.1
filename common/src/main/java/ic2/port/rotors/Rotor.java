package ic2.port.rotors;

import java.util.Locale;

/** Diameter, durability, aerodynamic efficiency and wind limits from BlocksItems. */
public enum Rotor {
    WOOD(5, 10800, .25f, 10, 60),
    BRONZE(7, 86400, .5f, 14, 75),
    IRON(7, 86400, .5f, 14, 75),
    STEEL(9, 172800, .75f, 17, 90),
    CARBON(11, 604800, 1f, 20, 110);

    public enum Flow {
        WIND, RIVER, OCEAN;

        public boolean reverse(int facingX, int facingZ, boolean shoreInFront) {
            return switch (this) {
                case WIND -> false;
                case RIVER -> facingX > 0 || facingZ < 0;
                case OCEAN -> shoreInFront;
            };
        }
    }
    public enum Status { MISSING, BIOME, BLOCKED, OVERLAP, WEAK, RUNNING, OVERLOADED }
    public record Output(int ku, int wear, double strength) {}
    public static final Output STOPPED = new Output(0, 0, 0);
    public final int diameter, durability, min, max;
    public final float efficiency;
    Rotor(int diameter, int durability, float efficiency, int min, int max) {
        this.diameter = diameter;
        this.durability = durability;
        this.efficiency = efficiency;
        this.min = min;
        this.max = max;
    }
    public String material() { return name().toLowerCase(Locale.ROOT); }
    public String item() { return "rotor_" + material(); }
    public String blade() { return material() + "_rotor_blade"; }
    public boolean acceptsWater() { return this != WOOD; }
    public int diameter(Flow flow) { return flow == Flow.RIVER ? (diameter + 1) * 2 / 3 : diameter; }
    public int health(int damage) {
        return (int) (100f - (float) Math.clamp(damage, 0, durability) / durability * 100f);
    }
    public Status windStatus(double strength) {
        if (strength < min) return Status.WEAK;
        return strength > max ? Status.OVERLOADED : Status.RUNNING;
    }
    /** Original speed is in degrees per millisecond. Water wheels run at one tenth speed. */
    public float rotation(Flow flow, double strength, boolean reverse) {
        if (flow == Flow.WIND) return 50f * (float) Math.clamp((strength - min) / max, 0, 2);
        return (reverse ? -5f : 5f) * (float) strength;
    }
    public int crossSection(Flow flow) {
        int width = diameter(flow) / 2 * 4 + 1;
        return width * width;
    }
    public double obstruction(Flow flow, int occupied) {
        if (occupied < 0) return 1;
        return occupied <= (diameter(flow) + 1) / 2 ? 0 : Math.min(1d, (double) occupied / crossSection(flow));
    }
    public Output wind(double strength, int occupied, float multiplier) {
        if (occupied < 0) return STOPPED;
        double speed = Math.max(0, strength * (1 - Math.pow(obstruction(Flow.WIND, occupied), 2)));
        if (speed < min) return new Output(0, 0, speed);
        return new Output((int) (speed * (10f * multiplier) * efficiency), speed <= max ? 1 : 4, speed);
    }
    public Output water(Flow flow, long time, int distance, int occupied, float variation, float multiplier) {
        if (!acceptsWater() || flow == Flow.WIND || occupied < 0) return STOPPED;
        double obstruction = obstruction(flow, occupied);
        float speed;
        int amount;
        if (flow == Flow.OCEAN) {
            float wave = (float) Math.sin(time * Math.PI / 6000d);
            wave *= Math.abs(wave);
            speed = (float) (wave * distance / 100f * (1 - obstruction * obstruction));
            amount = (int) ((int) (speed * 3000f) * efficiency);
        } else {
            speed = Math.clamp(distance, 20, 50) / 50f;
            amount = (int) ((int) (speed * 1000f) * (efficiency * (1 - .3f * variation - .1f * (float) obstruction)));
        }
        return new Output((int) Math.abs(amount * (.2f * multiplier)), flow == Flow.OCEAN ? 2 : 1, speed);
    }
}
