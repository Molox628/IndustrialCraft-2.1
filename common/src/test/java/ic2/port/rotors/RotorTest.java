package ic2.port.rotors;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static ic2.port.rotors.Rotor.*;

final class RotorTest {
    @Test void windLimitsWearAndObstructions() {
        assertEquals(5, Rotor.values().length);
        assertEquals(0, WOOD.wind(9, 0, 1).ku());
        assertEquals(25, WOOD.wind(10, 0, 1).ku());
        assertEquals(1, WOOD.wind(60, 0, 1).wear());
        assertEquals(4, WOOD.wind(61, 0, 1).wear());
        assertEquals(0, CARBON.wind(80, CARBON.crossSection(Flow.WIND), 1).ku());
        assertEquals(STOPPED, IRON.wind(50, -1, 1));
        assertEquals(800, CARBON.wind(80, 6, 1).ku());
    }
    @Test void tidesAndRiver() {
        assertFalse(WOOD.acceptsWater());
        assertEquals(STOPPED, WOOD.water(Flow.RIVER, 0, 50, 0, 0, 1));
        assertEquals(600, CARBON.water(Flow.OCEAN, 3000, 100, 0, 0, 1).ku());
        assertEquals(600, CARBON.water(Flow.OCEAN, 9000, 100, 0, 0, 1).ku());
        assertEquals(0, CARBON.water(Flow.OCEAN, 6000, 100, 0, 0, 1).ku());
        assertEquals(100, BRONZE.water(Flow.RIVER, 0, 80, 0, 0, 1).ku());
        assertEquals(40, IRON.water(Flow.RIVER, 0, 10, 0, 0, 1).ku());
        assertEquals(8, CARBON.diameter(Flow.RIVER));
    }
    @Test void barrelAgesAndLocksCompositionOnceOpened() {
        var b = new Barrel();
        var random = new Random(2);
        b.add("ic2:water_cell", 1, random);
        b.add("minecraft:water_bucket", 1, random);
        b.add("minecraft:wheat", 1, random);
        b.add("ic2:hops", 1, random);
        for (int i = 0; i < 96000; i++) b.tick();
        assertEquals(new Barrel.Mug(2, 3, 3, 0), b.pour());
        assertEquals(0, b.add("ic2:hops", 10, random));
        assertEquals(new Barrel.Mug(2, 3, 3, 0), b.pour());
        assertNull(b.pour());
        assertEquals(17496000, Barrel.duration(4));
    }
    @Test void rumCannotMixWithBeer() {
        var b = new Barrel();
        var random = new Random(2);
        assertEquals(32, b.add("minecraft:sugar_cane", 64, random));
        assertEquals(0, b.add("ic2:water_cell", 1, random));
        for (int i = 0; i < Barrel.rumTime(32); i++) b.tick();
        assertEquals(100, b.pour().progress());
        assertEquals(100, b.pour().progress());
    }
    @Test void terraformerSearchIncreasesAfterFailuresAndShrinksAfterSuccess() {
        assertEquals(7, Blueprint.values().length);
        assertEquals(8000, Blueprint.MUSHROOM.cost(true));
        assertEquals(800, Blueprint.MUSHROOM.cost(false));
        assertEquals(12, Blueprint.IRRIGATION.radius(0, false));
        assertEquals(60, Blueprint.IRRIGATION.radius(10, false));
        assertEquals(6, Blueprint.IRRIGATION.radius(0, true));
    }
}
