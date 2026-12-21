package ic2.port.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.HexFormat;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.zip.ZipFile;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class ExperimentalConfigTest {
    @Test void freshInstallUsesAllExperimentalDefaults(@TempDir Path folder) throws Exception {
        var config = folder.resolve("config");
        ExperimentalConfig.load(config);
        var generated = Files.readString(config.resolve("IC2.ini"));
        assertEquals(ExperimentalConfig.parse(generated), ExperimentalConfig.entries());
        assertEquals(117, ExperimentalConfig.entries().size());

        // Pin every key and value without tying the defaults to comments, whitespace or order.
        var digest = MessageDigest.getInstance("SHA-256");
        new TreeMap<>(ExperimentalConfig.entries()).forEach((key, value) ->
                digest.update((key + "=" + value + "\n").getBytes(UTF_8)));
        assertEquals("118217a69650ac245d23821a4b1eec74f2cb79c424f3c6c6d10c8feb80eba906",
                HexFormat.of().formatHex(digest.digest()));
        assertFalse(ExperimentalConfig.entries().containsKey("worldgen/copper/additional"));
        assertEquals("1333", ExperimentalConfig.text("balance/uu-values/predefined/IC2:misc_resource#iridium_shard", ""));
        assertEquals("", ExperimentalConfig.text("balance/recyclerWhitelist", "missing"));
        assertEquals(1, ExperimentalConfig.number("balance/energy/generator/nuclear", -1));
        assertTrue(ExperimentalConfig.flag("misc/enableEnetExplosions", false));
    }

    @Test @EnabledIfEnvironmentVariable(named = "IC2_ORIGINAL_JAR", matches = ".+")
    void compareGeneratedFileAgainstLocalReference(@TempDir Path folder) throws Exception {
        ExperimentalConfig.load(folder);
        var generated = Files.readString(folder.resolve("IC2.ini"));
        try (var archive = new ZipFile(System.getenv("IC2_ORIGINAL_JAR"));
             var stream = archive.getInputStream(archive.getEntry("assets/ic2/config/general.ini"))) {
            var reference = new String(stream.readAllBytes(), UTF_8);
            assertEquals(ExperimentalConfig.parse(reference), ExperimentalConfig.parse(generated));
            assertTrue(Collections.disjoint(comments(reference), comments(generated)),
                    "The template must use independently written comments");
        }
    }

    private static Set<String> comments(String ini) {
        return ini.lines().map(String::strip)
                .filter(line -> line.startsWith(";") || line.startsWith("#"))
                .map(line -> line.substring(1).strip()).filter(line -> !line.isEmpty())
                .collect(Collectors.toSet());
    }

    @Test void defaultsAndUserOverrides(@TempDir Path folder) throws Exception {
        ExperimentalConfig.load(folder);
        var ini = folder.resolve("IC2.ini");
        var original = Files.readString(ini);
        String override = "; user settings\r\n[balance / energy / generator]\r\nnuclear = 2.5\r\n"
                + "[misc]\r\nenableEnetExplosions=false\r\n[worldgen/copper]\r\nadditional=yes\r\n"
                + "[balance/SteamKineticGenerator]\r\nrotorlivetime = 1200\r\n[custom]\r\nextra = a=b";
        Files.writeString(ini, override);
        try {
            ExperimentalConfig.load(folder);
            assertEquals(override, Files.readString(ini));
            assertEquals(2.5, ExperimentalConfig.number("balance/energy/generator/nuclear", -1));
            assertFalse(ExperimentalConfig.flag("misc/enableEnetExplosions", true));
            assertTrue(ExperimentalConfig.flag("worldgen/copper/additional", false));
            assertEquals(1200, ExperimentalConfig.number("balance/SteamKineticGenerator/rotorlivetime", -1));
            assertEquals("a=b", ExperimentalConfig.text("custom/extra", ""));
            assertEquals("Experimental", ExperimentalConfig.text("profiles/selected", ""));
            Files.writeString(ini, "[profiles]\nselected = Classic\n");
            assertThrows(IllegalArgumentException.class, () -> ExperimentalConfig.load(folder));
            assertEquals("[profiles]\nselected = Classic\n", Files.readString(ini));
        } finally {
            Files.writeString(ini, original);
            ExperimentalConfig.load(folder);
        }
    }
}
