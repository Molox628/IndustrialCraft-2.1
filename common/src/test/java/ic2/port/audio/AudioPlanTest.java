package ic2.port.audio;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import static ic2.port.audio.AudioPlan.*;
import static org.junit.jupiter.api.Assertions.*;

class AudioPlanTest {
    @EnabledIfEnvironmentVariable(named = "IC2_ORIGINAL_JAR", matches = ".+")
    @Test void originalFilesHaveDistinctPackSafeEventsAndValidAudioHeaders() throws IOException {
        assertEquals(66, FILES.size());
        assertEquals(FILES.size(), new HashSet<>(FILES.values()).size());
        String definitions;
        try (var in = getClass().getResourceAsStream("/assets/ic2/sounds.json")) {
            assertNotNull(in);
            definitions = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        for (String id : FILES.values()) {
            String path = id.equals("treetap") ? "tools/treetap" : id;
            assertTrue(id.matches("[a-z0-9/_-]+"), id);
            assertTrue(definitions.contains("\"" + id + "\""), id);
            assertTrue(definitions.contains("\"ic2:" + path + "\""), id);
            try (var in = getClass().getResourceAsStream("/assets/ic2/sounds/" + path + ".ogg")) {
                assertNotNull(in, path);
                assertEquals("OggS", new String(in.readNBytes(4), StandardCharsets.US_ASCII));
            }
        }
    }

    @Test void standardMachinesDoNotConfuseInterruptionCompletionOrIdle() {
        for (String id : List.of("macerator", "compressor", "extractor", "recycler", "electric_furnace")) {
            assertEquals(START, event(id, false, 0, 1, true));
            assertEquals(-1, event(id, true, 1, 2, true));
            assertEquals(INTERRUPTED, event(id, true, 2, 2, false));
            assertEquals(INTERRUPTED, event(id, true, 2, 0, false));
            assertEquals(-1, event(id, false, 2, 3, true));
            assertEquals(FINISHED, event(id, true, 99, 0, true));
            assertEquals(IDLE, event(id, true, 0, 0, false));
            assertEquals(-1, event(id, false, 0, 0, false));
            assertEquals(START, event(id, true, 0, 1, true));
        }
    }

    @Test void reenteringAnActiveChunkRestartsExactlyOneOperation() {
        assertTrue(beginOperation(-1, true, true));
        assertFalse(beginOperation(-1, false, true));
        assertFalse(beginOperation(-1, true, false));
        assertFalse(beginOperation(FINISHED, true, true));
        assertFalse(beginOperation(INTERRUPTED, true, false));
        assertTrue(beginOperation(START, false, true));
    }

    @Test void activeSourcesResolveToOriginalFileNames() {
        for (String name : List.of("generator", "geo_generator", "semifluid_generator", "wind_generator",
                "water_generator", "nuclear_reactor", "mass_fabricator", "matter_generator", "teleporter",
                "pump", "miner", "iron_furnace", "terraformer", "electric_furnace", "induction_furnace"))
            assertTrue(FILES.containsKey(loop(name)), name);
        for (String name : List.of("macerator", "compressor", "extractor", "recycler"))
            assertTrue(FILES.containsKey(operation(name)), name);
        for (String name : List.of("electric_furnace", "induction_furnace"))
            for (String phase : List.of("Start", "Loop", "Stop")) assertTrue(FILES.containsKey(furnace(name, phase)));
        assertTrue(FILES.containsKey(INTERRUPT));
        assertTrue(FILES.containsKey(SCRAP));
    }

    @Test void drillAndLaserRespectLegacyThresholdsAndModeGroups() {
        assertTrue(drill(1).endsWith("DrillSoft.ogg"));
        assertTrue(drill(1.01f).endsWith("DrillHard.ogg"));
        assertEquals(drill(-1), drill(2));
        assertEquals(laser(0), laser(3));
        assertEquals(laser(0), laser(4));
        assertEquals(laser(5), laser(7));
        assertTrue(laser(1).endsWith("LowFocus.ogg"));
        assertTrue(laser(2).endsWith("LongRange.ogg"));
        assertTrue(laser(5).endsWith("Scatter.ogg"));
        assertTrue(laser(6).endsWith("Explosive.ogg"));
        for (int i = 0; i < 8; i++) assertTrue(FILES.containsKey(laser(i)));
    }

    @Test void equippedChainsawAlwaysIdlesAndSaberRequiresActiveMode() {
        assertEquals(Hand.SAW, Hand.select("ic2:chainsaw", 0));
        assertEquals(Hand.SAW, Hand.select("ic2:chainsaw", 1));
        assertEquals(Hand.EMPTY, Hand.select("ic2:nano_saber", 0));
        assertEquals(Hand.SABER, Hand.select("ic2:nano_saber", 1));
        assertEquals(Hand.EMPTY, Hand.select("ic2:drill", 1));
        assertTrue(FILES.containsKey(Hand.SABER.loop));
        assertTrue(FILES.containsKey(Hand.SAW.loop));
        assertTrue(FILES.containsKey("Tools/Jetpack/JetpackLoop.ogg"));
        assertTrue(FILES.containsKey("Machines/o-mat.ogg"));
    }

    @Test void experimentalCannersDoNotUseTheClassicCannerSound() {
        for (String id : List.of("canner", "solid_canner", "batbox", "block_cutter", "centrifuge")) {
            assertNull(operation(id));
            assertNull(loop(id));
            assertEquals(-1, event(id, false, 0, 1, true));
        }
    }

    @Test void legacyAttenuationIncludesVolumeAndTheOneBlockReferenceDistance() {
        var normal = new Settings(true, .5, 10, 32);
        assertEquals(12, normal.radius());
        assertEquals(.6, normal.gain(0), 1e-6);
        assertEquals(.6, normal.gain(1), 1e-6);
        assertEquals(.3, normal.gain(6.5), 1e-6);
        assertEquals(.15f, normal.output(normal.gain(6.5)), 1e-6);
        assertEquals(0, normal.gain(12));
        assertEquals(0, normal.gain(13));
        assertFalse(new Settings(true, 1, 16, 6).enabled());
        assertTrue(new Settings(true, 1, 16, 7).enabled());
        assertFalse(new Settings(true, 0, 16, 32).enabled());
        assertFalse(new Settings(false, 1, 16, 32).enabled());
    }

    @Test void geigerBandUsesUnscaledReactorOutputWhileHeatUsesTheRestOfTheByte() {
        assertNull(geiger(reactorData(0, 12000)));
        assertTrue(geiger(reactorData(199.99, 0)).endsWith("GeigerLowEU.ogg"));
        assertTrue(geiger(reactorData(200, 1000)).endsWith("GeigerMedEU.ogg"));
        assertTrue(geiger(reactorData(399.99, 5000)).endsWith("GeigerMedEU.ogg"));
        assertTrue(geiger(reactorData(400, 6000)).endsWith("GeigerHighEU.ogg"));
        assertEquals(9, reactorData(0, 9999) >> 2);
        assertEquals(255, reactorData(500, Integer.MAX_VALUE));
    }

    @Test void loadedGeneratorSoundFilesMatchTheExperimentalRegistry() throws IOException {
        Path path = Path.of("tools","legacy","effects.tsv");
        if (!Files.exists(path)) path = Path.of("..").resolve(path);
        var rows = Files.readAllLines(path);
        assertEquals(47, rows.size());
        for (String line : rows.subList(1, rows.size())) {
            var row = line.split("\t");
            assertEquals(row[4].equals("-") ? null : row[4], loop(row[0]), row[0]);
        }
    }

    @Test void amplifierFollowsStoredScrapBeforeConsumptionNotGeneratedBonus() {
        assertEquals(0, matterState(true, 100, 5000));
        assertEquals(0, matterState(false, 0, 5000));
        assertEquals(1, matterState(false, 100, 0));
        assertEquals(2, matterState(false, 100, 1));
        assertEquals(2, matterState(false, 100, 5000));
        assertTrue(FILES.containsKey(SCRAP));
    }

    @Test void inductionIsSilentWhenRedstoneOnlyMaintainsHeat() {
        assertEquals(0, inductionState(true, 1));
        assertEquals(0, inductionState(true, 0));
        assertEquals(0, inductionState(false, 16));
        assertEquals(1, inductionState(true, 15));
        assertEquals(1, inductionState(true, 16));
    }

    @Test void onlyTwoFlashMessagesAndTwentyCooldownTicksAreValid() {
        assertTrue(FILES.containsKey(TELE_USE));
        for (int data = -1; data <= 256; data++)
            assertEquals(data >= 0 && data <= 20 || data == 32 || data == 52, teleportSignal(data), "signal "+data);
        assertEquals(20, (FLASH | COOLDOWN) & ~FLASH);
        assertEquals(0, FLASH & ~FLASH);
    }
}
