package ic2.port.reactor;

import java.util.HashSet;
import org.junit.jupiter.api.Test;

import static ic2.port.reactor.CoolantInjector.*;
import static ic2.port.reactor.ReactorPart.*;
import static org.junit.jupiter.api.Assertions.*;

final class CoolantInjectorTest {
    @Test void onlyTheMatchingCondensatorAboveTheStrictThresholdCanBeServiced() {
        for (var target : new ReactorPart[]{RSH_CONDENSATOR,LZH_CONDENSATOR}) {
            int threshold = target == RSH_CONDENSATOR ? 17_000 : 85_000;
            assertFalse(eligible(target,target,-1));
            assertFalse(eligible(target,target,threshold));
            assertTrue(eligible(target,target,threshold+1));
            assertTrue(eligible(target,target,target.capacity));
            assertFalse(eligible(target,target,target.capacity+1));
            for (var actual : values()) {
                if (actual != target) assertFalse(eligible(target,actual,actual.capacity));
            }
        }
        assertFalse(eligible(URANIUM_FUEL_ROD,URANIUM_FUEL_ROD,URANIUM_FUEL_ROD.capacity));
    }

    @Test void theNumberOfRepairsIsBoundedByBothInputs() {
        assertEquals(0,budget(999,64));
        assertEquals(0,budget(1000,0));
        assertEquals(1,budget(1999,5));
        assertEquals(2,budget(2000,5));
        assertEquals(3,budget(48_000,3));
        assertEquals(48,budget(48_000,576));
        assertEquals(0,budget(-1,1));
        assertEquals(0,budget(1000,-1));
    }

    @Test void originalMenuOrderPreservesNineLegacyCoolantSlotsAndHidesTheDischargeSlot() {
        var slots = new HashSet<Integer>();
        for (int i = 0; i < 13; i++) {
            assertTrue(slots.add(physical(i)));
            if (i < 4) {
                assertEquals(9 + i, physical(i));
                assertEquals(152,x(i));
                assertEquals(8+18*i,y(i));
            } else {
                assertEquals(i-4,physical(i));
                assertEquals(62 + 18*((i-4)%3),x(i));
                assertEquals(17 + 18*((i-4)/3),y(i));
            }
        }
        assertFalse(slots.contains(DISCHARGE));
        assertEquals(14,SIZE);
        assertThrows(IndexOutOfBoundsException.class, () -> physical(13));
        assertThrows(IndexOutOfBoundsException.class, () -> physical(-1));
    }
}
