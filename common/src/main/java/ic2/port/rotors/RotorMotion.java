package ic2.port.rotors;

import java.util.List;

/**
 * A point on the angular trajectory. Clients joining an already moving rotor can
 * reconstruct its current phase from the same world clock as existing viewers.
 */
public record RotorMotion(Rotor rotor, int diameter, long tick, float angle, float speed) {
    public static final RotorMotion EMPTY = new RotorMotion(null, 0, 0, 0, 0);

    public record Blade(float x, float y, float z) {}
    // KineticGeneratorRotor sets these angles in radians, with a common pivot (-8, 0, 0).
    public static final List<Blade> BLADES = List.of(new Blade(0, -.5f, 0), new Blade(3.1f, .5f, 0),
            new Blade(4.7f, 0, .5f), new Blade(1.5f, 0, -.5f));

    public static RotorMotion restore(Rotor rotor, boolean water, int diameter, long tick, float angle, float speed) {
        if (rotor == null || water && !rotor.acceptsWater()) return EMPTY;
        if (diameter != rotor.diameter && (!water || diameter != rotor.diameter(Rotor.Flow.RIVER)))
            diameter = rotor.diameter;
        if (!Float.isFinite(angle)) angle = 0;
        if (!Float.isFinite(speed) || (water ? Math.abs(speed) > 10f : speed < 0 || speed > 100f)) speed = 0;
        return new RotorMotion(rotor, diameter, tick, angle % 360, speed);
    }

    /** BaseRotorGenerator has a fixed, two-block iron rotor, turning at 0.4 degrees/ms. */
    public static RotorMotion mill(long tick, float angle, float speed) {
        if (!Float.isFinite(angle)) angle=0;
        if (!Float.isFinite(speed) || speed<0 || speed>21) speed=0;
        return new RotorMotion(Rotor.IRON, 2, tick, angle % 360, speed);
    }

    public RotorMotion updateMill(boolean powered, int nearbyWater, long time) {
        float speed=powered ? 20f : 20f * (Math.clamp(nearbyWater,0,26)/25f);
        return update(Rotor.IRON,2,speed,time);
    }

    public float angleAt(long time, float partial) {
        return (float) ((angle + (time - tick + (double) partial) * speed) % 360.0);
    }

    public RotorMotion update(Rotor next, int size, float degreesPerTick, long time) {
        if (next == null) return EMPTY;
        if (next == rotor && size == diameter && speed == degreesPerTick) return this;
        return new RotorMotion(next, size, time, angleAt(time, 0), degreesPerTick);
    }
}
