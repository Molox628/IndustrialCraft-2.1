package ic2.port.crops;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import static ic2.port.crops.Crop.*;
import static org.junit.jupiter.api.Assertions.*;

final class CropTest {
    private static final Plot.Terrain FIELD = new Plot.Terrain(15, 2, 0, 9, false, Set.of());

    @TestFactory List<DynamicTest> registeredCards() throws IOException {
        var tests = new ArrayList<DynamicTest>();
        var seen = EnumSet.noneOf(Crop.class);
        List<String> rows = Files.readAllLines(Path.of(System.getProperty("ic2.reference"), "crops.tsv"));
        assertEquals(53, rows.size());
        for (String row : rows.subList(1, rows.size())) {
            String[] cells = row.split("\t");
            assertEquals(8, cells.length);
            Crop card = Crop.find(cells[0]);
            assertNotNull(card, cells[0]);
            assertTrue(seen.add(card), cells[0]);
            tests.add(DynamicTest.dynamicTest(card.id(), () -> {
                assertEquals(Integer.parseInt(cells[1]), card.tier);
                assertEquals(Integer.parseInt(cells[2]), card.maxSize);
                int regrowth = Integer.parseInt(cells[3]);
                if (card == STICKREED) {
                    // A mature stickreed picks one of three regrowth stages on each harvest.
                    var observed = new HashSet<Integer>();
                    var random = new Random(12);
                    for (int i = 0; i < 100; i++) observed.add(card.regrowth(4, random));
                    assertEquals(Set.of(1, 2, 3), observed);
                    assertTrue(observed.contains(regrowth));
                } else assertEquals(regrowth, card.regrowth(card.maxSize, new Random(42)));
                for (int size = 1; size <= 4; size++)
                    assertEquals(Integer.parseInt(cells[3 + size]), card.duration(size, 9, false), "stage " + size);
            }));
        }
        assertEquals(EnumSet.allOf(Crop.class), seen);
        return tests;
    }

    @Test void everyPlantHasItsOwnFrameAndGrowthRequirements() {
        var frames = new HashSet<Integer>();
        var rich = new Plot.Terrain(15, 10, 15, 10, false,
                Set.of("iron", "copper", "tin", "lead", "gold", "silver", "lava"));
        for (var card : Crop.values()) {
            for (int size = 1; size <= card.maxSize; size++) {
                assertTrue(frames.add(card.frame(size)));
                var terrain = card == REDWHEAT ? new Plot.Terrain(8, 0, 0, 9, false, Set.of()) : rich;
                assertEquals(size < card.maxSize, card.canGrow(size, terrain, 100, 100), card.id());
            }
        }
        assertEquals(221, frames.size());
        assertEquals(222, Crop.LAST_FRAME);
        assertFalse(FERRU.canGrow(3, FIELD, 0, 0));
        assertFalse(REDWHEAT.canGrow(2, FIELD, 0, 0));
        assertFalse(COCOA.canGrow(1, FIELD, 0, 2));
        assertFalse(RED_MUSHROOM.canGrow(1, FIELD, 0, 0));
    }

    @Test void repeatedHarvestResetsTheStageAndKeepsTheGenome() {
        var plot = new Plot();
        var wheat = Seed.base("minecraft:wheat_seeds");
        assertTrue(plot.plant(wheat, false, FIELD));
        var random = new Random(100);
        for (int harvest = 0; harvest < 2; harvest++) {
            for (int i = 0; i < 250 && plot.size() != 7; i++) plot.tick(FIELD, List.of(), random);
            assertEquals(7, plot.size());
            plot.harvest(false, random);
            assertEquals(2, plot.size());
            assertEquals(wheat, plot.seed());
        }
    }

    @Test void fertilizerWaterAndHerbicideAreIndependentAndSurviveSaving() {
        var plot = new Plot();
        assertEquals(200, plot.hydrate(1000));
        assertEquals(0, plot.hydrate(100));
        assertEquals(100, plot.weedEx(1000, true));
        assertEquals(50, plot.weedEx(1000, false));
        assertTrue(plot.fertilize(false));
        assertEquals(5, plot.nutrients(FIELD));
        assertEquals(12, plot.humidity(FIELD));
        assertTrue(plot.plant(Seed.base("minecraft:cocoa_beans"), false, FIELD));
        plot.tick(FIELD, List.of(), new Random(1));
        assertEquals(89, plot.state().fertilizer());
        assertEquals(199, plot.state().water());
        var restored = new Plot();
        restored.restore(plot.state());
        assertEquals(plot.state(), restored.state());
    }

    @Test void mutationWeightsAndFertilityFollowTheCardProperties() {
        assertEquals(500, WHEAT.ratioTo(WHEAT));
        assertEquals(15, WHEAT.ratioTo(CARROTS));
        assertEquals(25, BIRCH_SAPLING.ratioTo(SPRUCE_SAPLING));
        assertEquals(0, DIAREED.ratioTo(WHEAT));
        assertEquals(2, new Seed(WHEAT, 30, 0, 31, 0).fertility());
        var random = new Random(12);
        var plot = new Plot(Set.of(WEED, REDWHEAT));
        var observed = EnumSet.noneOf(Crop.class);
        for (int i = 0; i < 500; i++) {
            var child = plot.cross(FIELD, List.of(new Seed(WHEAT, 30, 1, 6, 4), new Seed(CARROTS, 31, 0, 12, 4)), random);
            assertTrue(child.growth() >= 28 && child.growth() <= 31);
            assertTrue(child.gain() >= 0 && child.gain() <= 2);
            assertTrue(child.resistance() >= 7 && child.resistance() <= 11);
            assertEquals(0, child.scan());
            observed.add(child.crop());
        }
        assertFalse(observed.contains(WEED));
        assertFalse(observed.contains(REDWHEAT));
        assertTrue(observed.containsAll(List.of(WHEAT, CARROTS)));
        assertTrue(observed.size() > 2);
    }

    @Test void doubleSticksAllowSpreadingAndCrossing() {
        var parent = new Plot();
        var seed = new Seed(FLAX, 12, 13, 7, 4);
        parent.restore(new Plot.State(seed, 4, 0, 0, 0, 0, false));
        var plot = new Plot(Set.of(WEED));
        assertTrue(plot.doubleSticks());
        assertFalse(plot.doubleSticks());
        assertFalse(plot.plant(seed, true, FIELD));
        var random = new Random(8);
        for (int i = 0; i < 100 && plot.crossing(); i++) plot.tick(FIELD, List.of(parent), random);
        assertFalse(plot.crossing());
        assertEquals(new Seed(FLAX, 12, 13, 7, 0), plot.seed());
        plot.clear();
        plot.doubleSticks();
        for (int i = 0; i < 500 && plot.crossing(); i++) plot.tick(FIELD, List.of(parent, parent), random);
        assertNotNull(plot.seed());
        assertFalse(plot.crossing());
    }

    @Test void seedAnalyzerConsumesFourDistinctChargesAndStopsAtLevelFour() {
        var seed = Seed.base("minecraft:sugar_cane");
        assertEquals(new Seed(REED, 3, 0, 2, 0), seed);
        for (int cost : new int[]{10, 90, 900, 9000}) {
            assertEquals(cost, seed.scanCost());
            seed = seed.analyze();
        }
        assertEquals(new Seed(REED, 3, 0, 2, 4), seed);
        assertEquals(0, seed.scanCost());
        assertSame(seed, seed.analyze());
    }
}
