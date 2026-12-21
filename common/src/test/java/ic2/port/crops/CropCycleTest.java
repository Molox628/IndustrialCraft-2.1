package ic2.port.crops;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static ic2.port.crops.Crop.*;
import static org.junit.jupiter.api.Assertions.*;

final class CropCycleTest {
    private static final List<String> STARTERS = List.of("wheat_seeds", "melon_seeds", "pumpkin_seeds",
            "dandelion", "poppy", "sugar_cane", "cocoa_beans", "nether_wart", "carrot", "potato",
            "red_mushroom", "brown_mushroom", "cactus", "beetroot_seeds", "oak_sapling", "birch_sapling",
            "jungle_sapling", "dark_oak_sapling", "spruce_sapling", "acacia_sapling");

    private static Plot.Terrain field(Crop crop) {
        String root = switch (crop) {
            case FERRU -> "iron";
            case AURELIA -> "gold";
            case CYPRIUM -> "copper";
            case STAGNIUM -> "tin";
            case PLUMBISCUS -> "lead";
            case SHINING -> "silver";
            case EATINGPLANT -> "lava";
            default -> "";
        };
        return new Plot.Terrain(crop == REDWHEAT ? 9 : 15, 5, 5, 9, false,
                root.isEmpty() ? Set.of() : Set.of(root));
    }

    private static void tend(Plot plot) {
        if (plot.waterSpace() >= 100) plot.hydrate(100);
        if (plot.state().fertilizer() < 10) plot.fertilize(false);
    }

    private static Plot grow(Seed seed, boolean bag, Random random) {
        var plot = new Plot();
        var field = field(seed.crop());
        tend(plot);
        assertTrue(plot.plant(seed, bag, field), seed.crop().id());
        int target = Math.max(seed.crop().optimal(), 3);
        for (int i = 0; i < 5000 && plot.size() < target; i++) {
            tend(plot);
            plot.tick(field, List.of(), random);
        }
        assertEquals(seed, plot.seed());
        assertEquals(target, plot.size(), seed.crop().id());
        return plot;
    }

    @Test void everyCardCanBeObtainedStartingWithVanillaPlantsAlone() {
        var plants = new EnumMap<Crop, Plot>(Crop.class);
        var random = new Random(28222);
        for (String item : STARTERS) {
            Seed seed = Seed.base("minecraft:" + item);
            assertNotNull(seed, item);
            plants.put(seed.crop(), grow(seed, false, random));
        }
        assertEquals(20, plants.size());
        // Only use mature parents from earlier generations. Two copies can be obtained by spreading.
        for (int generation = 0; generation < 4; generation++) {
            var parents = EnumSet.copyOf(plants.keySet());
            parents.remove(WEED);
            for (Crop target : values()) {
                if (plants.containsKey(target)) continue;
                var field = field(target);
                var parent = parents.stream().filter(p -> p.canCross(plants.get(p).size())
                                && p.canGrow(1, field, 100, 90) && target.ratioTo(p) > 0)
                        .max(Comparator.comparingInt(target::ratioTo)).orElse(null);
                if (parent == null) continue;
                var plot = new Plot();
                tend(plot);
                var seed = plants.get(parent).seed();
                // Use the actual weighted draw, including all competing crops and mutation rules.
                Seed child = null;
                for (int i = 0; i < 20000; i++) {
                    child = plot.cross(field, List.of(seed, seed), random);
                    if (child.crop() == target) break;
                }
                assertEquals(target, child.crop());
                if (target == WEED) {
                    assertFalse(plot.plant(child, true, field));
                    continue;
                }
                plants.put(target, grow(child, true, random));
            }
        }
        assertEquals(EnumSet.of(WEED), EnumSet.complementOf(EnumSet.copyOf(plants.keySet())));
        for (var entry : plants.entrySet()) {
            var crop = entry.getKey();
            var mature = entry.getValue().state();
            var plot = new Plot();
            boolean obtained = false;
            for (int i = 0; i < 64 && !obtained; i++) {
                plot.restore(mature);
                var drops = plot.harvest(true, random);
                assertTrue(plot.size() < mature.size(), crop.id());
                obtained = drops.stream().anyMatch(drop -> drop.count() > 0 && !drop.item().isEmpty());
            }
            assertTrue(obtained, crop.id());
            assertEquals(mature.seed(), plot.seed(), crop.id());
        }
    }

    @Test void trowelPreservesCrossingAfterNaturalInfestationAndReload() {
        var plot = new Plot();
        plot.doubleSticks();
        plot.hydrate(50);
        plot.fertilize(true);
        var random = new Random(22);
        for (int i = 0; i < 1000 && plot.seed() == null; i++)
            plot.tick(field(WEED), List.of(), random);
        assertEquals(WEED, plot.crop());
        var loaded = new Plot();
        loaded.restore(plot.state());
        int removed = loaded.weed();
        assertEquals(plot.size(), removed);
        assertEquals(0, loaded.weed());
        assertTrue(loaded.crossing());
        assertNull(loaded.seed());
        assertEquals(plot.state().water(), loaded.state().water());
        assertEquals(plot.state().fertilizer(), loaded.state().fertilizer());
    }

    private static Plot mature(Seed seed, int herbicide) {
        var plot = new Plot();
        plot.restore(new Plot.State(seed, seed.crop().maxSize, 0, 0, 0, herbicide, false));
        return plot;
    }

    @Test void threeAndFourParentsAverageBeforeMutationAndResetScan() {
        var parents = List.of(mature(new Seed(WHEAT, 31, 1, 0, 4), 0),
                mature(new Seed(WHEAT, 31, 5, 0, 4), 0), mature(new Seed(WHEAT, 31, 7, 0, 4), 0),
                mature(new Seed(WHEAT, 31, 30, 0, 4), 0));
        for (int count : List.of(3, 4)) for (int sign : List.of(-1, 1)) {
            var crossed = new Plot(EnumSet.complementOf(EnumSet.of(WHEAT)));
            crossed.doubleSticks();
            // Accept every parent, then force either endpoint of IC2's [-count, count] mutation.
            crossed.tick(field(WHEAT), parents.subList(0, count), new Random(2) {
                @Override public int nextInt(int bound) {
                    return sign > 0 && bound == count * 2 + 1 ? bound - 1 : 0;
                }
            });
            int gain = count == 3 ? 4 : 10;
            assertFalse(crossed.crossing());
            assertEquals(new Seed(WHEAT, sign < 0 ? 31 - count : 31,
                    gain + sign * count, sign < 0 ? 0 : count, 0), crossed.seed());
        }
    }

    @Test void resistancePrecedesWeedExAndEachBlockedInfestationCostsFive() {
        var weed = mature(new Seed(WEED, 31, 0, 0, 0), 0);
        var plant = mature(new Seed(WHEAT, 1, 1, 31, 4), 10);
        var random = new Random(7);
        assertFalse(weed.infest(plant, random));
        assertEquals(10, plant.state().herbicide());
        plant = mature(new Seed(WHEAT, 1, 1, 0, 4), 10);
        for (int remaining : List.of(5, 0)) {
            assertFalse(weed.infest(plant, random));
            assertEquals(remaining, plant.state().herbicide());
            assertEquals(WHEAT, plant.crop());
        }
        assertTrue(weed.infest(plant, random));
        assertEquals(1, plant.size());
        assertEquals(new Seed(WEED, 31, 0, 0, 0), plant.seed());
    }

    @Test void terrainBonusesUseRainAndTemperatureAndCountStorageOnlyOnce() {
        assertEquals(-20, Plot.Terrain.humidityBonus(0, 2));
        assertEquals(20, Plot.Terrain.humidityBonus(1, 1));
        assertEquals(0, Plot.Terrain.humidityBonus(.5f, .8f));
        assertEquals(-1, Plot.Terrain.humidityBonus(.4f, .8f));
        var plot = new Plot();
        plot.hydrate(200);
        plot.fertilize(true);
        var raw = new Plot.Terrain(15, 3, 5, 9, false, Set.of());
        var stored = new Plot.Terrain(15, 13, 10, 9, false, Set.of(), true);
        assertEquals(plot.humidity(raw), plot.humidity(stored));
        assertEquals(plot.nutrients(raw), plot.nutrients(stored));
    }
}
