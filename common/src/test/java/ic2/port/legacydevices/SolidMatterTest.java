package ic2.port.legacydevices;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

@ic2.port.assets.RequiresImport
class SolidMatterTest {
    @Test void experimentalFabricatorNeedsTwentyScrapsAndOneMillionEu() {
        int scrap = 0, consumed = 0, taken = 0;
        for (int tick = 1; tick <= 1954; tick++) {
            var step = SolidMatter.advance(1000000, 1000000, 1000000, scrap, consumed, 3,
                    false, taken < 20 ? "ic2:scrap" : "", true);
            if (step.takeInput()) taken++;
            scrap = step.scrap();
            consumed = step.consumed();
            assertEquals(tick == 1954, step.produced());
            assertTrue(step.active());
        }
        assertEquals(20, taken);
        assertEquals(0, consumed);
        assertEquals(0, scrap);
    }

    @Test void absorptionRespectsPauseTierThresholdAndStoredEu() {
        var paused = SolidMatter.advance(5000, 1000000, 1000000, 0, 0, 3, true, "ic2:scrap_box", true);
        assertEquals(new SolidMatter.Step(0, 0, false, false, false), paused);
        var first = SolidMatter.advance(5000, 1000000, 1000000, 99999, 0, 4, false, "ic2:scrap_box", true);
        assertEquals(new SolidMatter.Step(547951, 2048, true, false, true), first);
        var next = SolidMatter.advance(2100, 1000000, 1000000, first.scrap(), 2048, 4, false, "ic2:scrap", true);
        assertEquals(new SolidMatter.Step(547899, 2100, false, false, true), next);
    }

    @Test void pendingProductIsDeliveredOnceAfterClearingWithoutTakingAnotherAmplifier() {
        var blocked = SolidMatter.advance(1000000, 1000000, 1000000, 600, 999488, 3, false, "", false);
        assertEquals(new SolidMatter.Step(88, 1000000, false, false, false), blocked);
        for (int t = 0; t < 200; t++) {
            assertEquals(blocked, SolidMatter.advance(1000000, 1000000, 1000000, 88, 1000000, 3,
                    t >= 100, "ic2:scrap_box", t >= 100));
        }
        var cleared = SolidMatter.advance(1000000, 1000000, 1000000, 88, 1000000, 3, false, "ic2:scrap_box", true);
        assertEquals(new SolidMatter.Step(88, 0, false, true, true), cleared);
        assertFalse(SolidMatter.advance(0, 1000000, 1000000, 88, 0, 3, false, "", true).produced());
    }

    @Test void randomizedOutputAndPauseNeverProduceUnpaidMatter() {
        var random = new java.util.Random(222L);
        for (int tier = 1; tier <= 5; tier++) {
            int capacity = 12347, eu = 0, scrap = 0, consumed = 0;
            int received = 0, fed = 0, produced = 0;
            for (int i = 0; i < 10000; i++) {
                int offer = Math.min(random.nextInt(2049), capacity - eu);
                received += offer;
                eu += offer;
                boolean pause = random.nextInt(5) == 0, room = random.nextInt(4) == 0;
                var step = SolidMatter.advance(eu, capacity, capacity, scrap, consumed, tier, pause, "ic2:scrap", room);
                if (step.produced()) {
                    assertTrue(room && !pause);
                    produced++;
                    eu -= capacity;
                }
                if (step.takeInput()) fed += 50000;
                scrap = step.scrap();
                consumed = step.consumed();
                assertTrue(consumed >= 0 && consumed <= eu && eu <= capacity);
                assertEquals(fed, produced * capacity + consumed + scrap);
                assertEquals(received, produced * capacity + eu);
            }
            assertTrue(produced > 0);
        }
    }

    @Test void assemblyPatternsKeepAbsolutePositionsAndCounts() {
        assertEquals(41, SolidMatter.RECIPES.size());
        assertNull(SolidMatter.RECIPES.get(1));
        assertEquals(new SolidMatter.Product("minecraft:oak_log", 8), SolidMatter.RECIPES.get(2));
        assertEquals(new SolidMatter.Product("minecraft:stone", 16), SolidMatter.RECIPES.get(16));
        assertEquals(new SolidMatter.Product("ic2:water_sheet", 1), SolidMatter.RECIPES.get(144));
        assertEquals(new SolidMatter.Product("minecraft:diamond", 1), SolidMatter.RECIPES.get(511));
        assertEquals(new SolidMatter.Product("ic2:iridium_ore", 1), SolidMatter.RECIPES.get(471));
    }
}
