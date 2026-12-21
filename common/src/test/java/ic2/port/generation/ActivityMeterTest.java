package ic2.port.generation;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Locale;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class ActivityMeterTest {
    @Test void everyTransitionMatchesTheOriginalGeneratorAcrossThreeWindows() throws Exception {
        Path reference = Path.of("tools","legacy","effects.tsv");
        if (!Files.exists(reference)) reference = Path.of("..").resolve(reference);
        int runs = 0;
        var rows = Files.readAllLines(reference);
        assertEquals(47, rows.size());
        for (String line : rows.subList(1,rows.size())) {
            String[] row = line.split("\t");
            if (row[0].equals("luminator_flat") || row[0].equals("generator")) {
                assertFalse(Boolean.parseBoolean(row[1]));
                continue;
            }
            var kind = Generation.valueOf(row[0].toUpperCase(Locale.ROOT));
            assertEquals(Boolean.parseBoolean(row[1]), ActivityMeter.forGenerator(kind) != null, row[0]);
            int phase = Integer.parseInt(row[5]);
            if (phase < 0) continue;
            ++runs;
            var meter = new ActivityMeter(phase);
            boolean previous = Boolean.parseBoolean(row[6]);
            int working = Integer.parseInt(row[7]);
            var transitions = new ArrayList<String>();
            for (int tick = 0; tick < 770; tick++) {
                boolean supplied = tick < 256 ? tick < working : tick < 512 ? tick - 256 >= working : tick < 768;
                boolean next = meter.tick(previous, supplied);
                if (next != previous) transitions.add(Integer.toString(tick));
                previous = next;
            }
            assertEquals(row[8], transitions.isEmpty() ? "-" : String.join(",", transitions), line);
        }
        assertEquals(40, runs);
    }

    @Test void onlyTheFourLegacyDelayedGeneratorsUseTheMeter() {
        for (var kind : Generation.values()) {
            boolean delayed = switch (kind) {
                case SOLAR_GENERATOR, WIND_GENERATOR, WATER_GENERATOR, RT_GENERATOR -> true;
                default -> false;
            };
            assertEquals(delayed, ActivityMeter.forGenerator(kind) != null, kind.name());
        }
    }

    @Test void aTieIsInactiveAndTheCurrentTickBelongsToTheNextPeriod() {
        for (int working : new int[] {0, 127, 128, 129, 255, 256}) {
            var meter = new ActivityMeter(0);
            boolean active = true;
            for (int i = 0; i < 256; i++) {
                active = meter.tick(active, i < working);
                assertFalse(active);
            }
            for (int i = 0; i < 256; i++) {
                active = meter.tick(active, i == 0);
                assertEquals(working > 128, active, "working=" + working + " at " + i);
            }
            assertFalse(meter.tick(active, true));
        }
    }

    @Test void eachInitialPhasePreservesTheOldPanelUntilItsFirstBoundary() {
        for (int phase = 0; phase < 256; phase++) {
            var meter = new ActivityMeter(phase);
            boolean active = true;
            for (int i = 0; i < ((256-phase)&255); i++) {
                active = meter.tick(active, false);
                assertTrue(active);
            }
            assertFalse(meter.tick(active, true));
        }
    }
}
