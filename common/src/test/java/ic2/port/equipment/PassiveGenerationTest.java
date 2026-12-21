package ic2.port.equipment;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class PassiveGenerationTest {
    @Test void staticBootsKeepFractionalEuBetweenWalkingIntervals() {
        assertEquals(0, PassiveGeneration.walking(0, 0, 3, 3));
        assertEquals(1, PassiveGeneration.walking(0, 0, 3, 4));
        assertEquals(3, PassiveGeneration.walking(Integer.MIN_VALUE, 0, Integer.MAX_VALUE, 0));
        double rest = 0;
        int energy = 0;
        for (int i = 0; i < 5; i++) {
            var output = PassiveGeneration.accumulate(rest, PassiveGeneration.walking(0, 0, -6, 0));
            energy += output.whole();
            rest = output.remainder();
        }
        assertEquals(6, energy);
        assertEquals(0, rest, 1e-12);
    }

    @Test void solarHelmetAccumulatesPartialLightAndRejectsInvalidData() {
        var rain = PassiveGeneration.accumulate(0, .6875);
        assertEquals(0, rain.whole());
        var sun = PassiveGeneration.accumulate(rain.remainder(), 1);
        assertEquals(new PassiveGeneration(1, .6875), sun);
        assertEquals(new PassiveGeneration(1, .375), PassiveGeneration.accumulate(sun.remainder(), .6875));
        for (double bad : new double[]{-1, 1, Double.NaN, Double.POSITIVE_INFINITY})
            assertEquals(new PassiveGeneration(1, 0), PassiveGeneration.accumulate(bad, 1));
    }
}
