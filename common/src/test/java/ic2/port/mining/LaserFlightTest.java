package ic2.port.mining;

import org.junit.jupiter.api.Test;
import static ic2.port.equipment.LaserSetting.*;
import static org.junit.jupiter.api.Assertions.*;

final class LaserFlightTest {
    @Test void emptyWorldTicksBeforeRemoval() {
        int[] ticks = {10, 4, 40, 10, 16, 24, 24, 10};
        for (var mode : values()) {
            var shot = LaserFlight.start(mode);
            for (int tick = 0; tick < ticks[mode.ordinal()]; tick++) {
                assertFalse(shot.spent(), mode + " " + tick);
                shot = shot.advance(1, true);
            }
            assertTrue(shot.spent());
            assertEquals(mode == EXPLOSIVE, shot.explosive());
        }
    }

    @Test void lowFocusIsLimitedByDistanceOrOneSuccessfulBreak() {
        var shot = LaserFlight.start(LOW_FOCUS);
        assertEquals(4, shot.range());
        assertEquals(1, shot.blockBreaks());
        assertEquals(5, shot.power());
        shot = shot.advance(1, true).hit(1.5f).advance(1, false);
        assertEquals(3.5f, shot.power());
        assertEquals(2, shot.range());
        assertEquals(0, shot.blockBreaks());
        assertTrue(shot.spent());
    }

    @Test void hardnessAtExactlyZeroStillAllowsTheFinalBreak() {
        var shot = LaserFlight.start(MINING);
        for (int i = 0; i < 5; i++) shot = shot.hit(1.5f).advance(1, false);
        assertEquals(0, shot.power());
        assertTrue(shot.spent());
        assertTrue(LaserFlight.start(MINING).hit(8).power() < 0);
        assertEquals(5, LaserFlight.start(MINING).hit(0).power());
    }

    @Test void livingTargetUsesIntegralPowerAndDoubleFireInHeatMode() {
        var normal = LaserFlight.start(MINING).advance(1, true);
        assertEquals(4, normal.damage());
        assertEquals(4, normal.fireSeconds());
        var hot = LaserFlight.start(SUPER_HEAT).advance(1, true);
        assertEquals(7, hot.damage());
        assertEquals(14, hot.fireSeconds());
        assertTrue(hot.smelted().spent());
    }
}
