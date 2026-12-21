package ic2.port.crops;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AnalyzerTest {
    @Test void fourDischargesPreserveGenesAndStopAtTheFourthReading() {
        var seed = new Seed(Crop.VENOMILIA, 29, 15, 11, 0);
        for (int cost : new int[]{10, 90, 900, 9000}) {
            assertEquals(cost, seed.scanCost());
            seed = seed.analyze();
        }
        assertEquals(new Seed(Crop.VENOMILIA, 29, 15, 11, 4), seed);
        assertSame(seed, seed.analyze());
        assertEquals(0, seed.scanCost());
    }

    @Test void originalCropCardsSupplyCreditAndTwoAttributeRows() {
        assertEquals("Snoochy", Crop.COFFEE.discoveredBy());
        assertEquals("Speiger", Crop.ACACIA_SAPLING.discoveredBy());
        assertEquals("Neowulf", Crop.TEARSTALKS.discoveredBy());
        assertEquals("Reed", Crop.REED.description(0));
        assertEquals("", Crop.REED.description(1));
        assertEquals("Creeper, Vine,", Crop.CREEPER_WEED.description(0));
        assertEquals("Explosive, Fire", Crop.CREEPER_WEED.description(1));
        for (var crop : Crop.values()) assertFalse(crop.discoveredBy().isBlank());
    }
}
