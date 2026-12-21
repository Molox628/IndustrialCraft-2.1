package ic2.port.materials;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LuminatorTest {
    @Test void gridGivesTwentyLitTicksAndComparatorTracksRemainingQuarterEu() {
        var lamp = new Luminator();
        assertFalse(lamp.tick(true));
        lamp.insert(5, false);
        assertFalse(lamp.tick(false));
        for (int left = 20; left > 0; left--) {
            assertEquals(left * 15 / 20, lamp.comparator());
            assertEquals((20-left) / 4, lamp.demand());
            assertTrue(lamp.tick(true));
        }
        assertFalse(lamp.tick(true));
        assertEquals(0, lamp.comparator());
    }

    @Test void inversionAndFractionSurviveReload() {
        var lamp = new Luminator();
        lamp.insert(2, false);
        lamp.invert();
        assertTrue(lamp.tick(false));
        var next = new Luminator();
        next.restore(lamp.quarters(), lamp.inverted());
        assertFalse(next.tick(true));
        assertEquals(7, next.quarters());
        next.insert(next.demand(), false);
        assertEquals(19, next.quarters());
        assertThrows(IllegalArgumentException.class, () -> next.insert(1, false));
        assertTrue(next.tick(false));
    }

    @Test void manualBypassesGridLimitWithoutRoundingUp() {
        var lamp = new Luminator();
        lamp.insert(10_000, true);
        assertEquals(0, lamp.demand());
        assertTrue(lamp.tick(true));
        assertEquals(0,lamp.manualSpace());
        assertThrows(IllegalArgumentException.class, () -> lamp.insert(1, true));
        assertThrows(IllegalArgumentException.class, () -> lamp.insert(-1, false));
        assertEquals(15, lamp.comparator());
        for (int i = 0; i < 39_999; i++) assertTrue(lamp.tick(true));
        assertFalse(lamp.tick(true));
        assertEquals(10_000, lamp.manualSpace());
    }

    @Test void invalidSaveCannotCreatePower() {
        var lamp = new Luminator();
        for (int invalid : new int[]{-1, 40001, Integer.MAX_VALUE, Integer.MIN_VALUE}) {
            lamp.restore(invalid, true);
            assertFalse(lamp.tick(false));
            assertEquals(5,lamp.demand());
            assertThrows(IllegalArgumentException.class, () -> lamp.insert(Integer.MAX_VALUE,true));
        }
    }
}
