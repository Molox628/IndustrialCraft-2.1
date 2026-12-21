package ic2.port.mining;

import ic2.port.equipment.LaserSetting;
import static ic2.port.equipment.LaserSetting.*;

/** One flight through the world, in the units used by EntityMiningLaser. */
record LaserFlight(float range, float power, int blockBreaks, boolean explosive, boolean smelt) {
    static LaserFlight start(LaserSetting mode) {
        return new LaserFlight(mode == LOW_FOCUS ? 4 : Float.POSITIVE_INFINITY, mode.power,
                mode == LOW_FOCUS ? 1 : Integer.MAX_VALUE, mode == EXPLOSIVE, mode == SUPER_HEAT);
    }

    boolean spent() { return !(range >= 1 && power > 0 && blockBreaks > 0); }

    // Empty space and transparent glass cost 0.5. A solid hit pays hardness instead.
    LaserFlight advance(double distance, boolean clear) {
        return new LaserFlight((float)(range - distance), clear ? power - .5f : power, blockBreaks, explosive, smelt);
    }

    LaserFlight hit(float hardness) {
        return new LaserFlight(range, power - hardness / 1.5f, blockBreaks - 1, explosive, smelt);
    }

    LaserFlight smelted() { return new LaserFlight(range, 0, blockBreaks, explosive, smelt); }
    int damage() { return Math.max(0, (int) power); }
    float fireSeconds() { return damage() * (smelt ? 2f : 1f); }
}
