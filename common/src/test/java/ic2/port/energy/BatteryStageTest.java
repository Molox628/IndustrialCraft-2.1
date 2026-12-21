package ic2.port.energy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class BatteryStageTest {
    @ParameterizedTest
    @EnumSource(Battery.class)
    void spriteChangesAtTheOriginalFourBoundaries(Battery battery) {
        int capacity = battery.capacity();
        assertEquals(0, battery.stage(0));
        int expected = 0;
        for (int step : new int[]{4, 10, 17, 23}) {
            int edge = (step * capacity + 25) / 26;
            assertEquals(expected, battery.stage(edge - 1));
            assertEquals(++expected, battery.stage(edge));
        }
        assertEquals(4, battery.stage(capacity));
        assertEquals(0, battery.stage(-1));
        assertEquals(4, battery.stage(Integer.MAX_VALUE));
    }
}
