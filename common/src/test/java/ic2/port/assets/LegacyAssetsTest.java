package ic2.port.assets;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

import static ic2.port.assets.LegacyAssets.Result.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class LegacyAssetsTest {
    @TempDir Path game;

    private static Set<String> keys(byte[] json) {
        var result = new HashSet<String>();
        var m = Pattern.compile("\"([A-Za-z0-9_.-]+)\"\\s*:").matcher(new String(json, UTF_8));
        while (m.find()) assertTrue(result.add(m.group(1)), "Duplicate translation key " + m.group(1));
        return result;
    }

    @Test void temporaryLabelsAndPortLabelsDoNotOverlap() throws Exception {
        var pending = new LegacyAssets(game).placeholderLanguages();
        assertEquals(Set.of("lang/en_us.json", "lang/ru_ru.json"), pending.keySet());
        for (String locale : LegacyTranslations.LOCALES) {
            String path = "lang/" + locale + ".json";
            Set<String> temporary = keys(pending.get(path));
            assertTrue(temporary.contains("block.ic2.macerator"));
            assertTrue(temporary.contains("ic2.description.kiln.middle"));
            assertEquals(locale.equals("en_us") ? 1023 : 984, temporary.size());
            try (var bundled = getClass().getResourceAsStream("/assets/ic2/" + path)) {
                assertNotNull(bundled);
                Set<String> own = keys(bundled.readAllBytes());
                assertTrue(own.contains("ic2.setup.title"));
                assertTrue(java.util.Collections.disjoint(temporary, own));
            }
        }
    }

    @Test void offlineSetupCreatesOnlyTheImportFolderAndCanBeRetried() throws Exception {
        var assets = new LegacyAssets(game);
        assertEquals(MISSING, assets.prepare(null));
        assertTrue(Files.isDirectory(game.resolve("ic2/import")));
        assertEquals(UNAVAILABLE, assets.prepare(() -> { throw new IOException("Offline"); }));
        assertEquals(UNAVAILABLE, assets.prepare(() -> { throw new IllegalArgumentException("Bad download metadata"); }));
        assertEquals(WRONG_FILE, assets.prepare(() -> new byte[LegacyAssets.LENGTH]));
        assertEquals(WRONG_FILE, assets.prepare(() -> new byte[39]));
        assertFalse(Files.exists(assets.pack));
        assertFalse(Files.exists(game.resolve("mods")));
    }

    @Test void damagedCacheAndWrongManualFileAreRecoverable() throws Exception {
        var assets = new LegacyAssets(game);
        assets.createFolder();
        Path manual = assets.folder.resolve(LegacyAssets.FILENAME);
        Files.writeString(manual, "truncated JAR");
        Files.writeString(assets.pack, "truncated ZIP");
        assertFalse(assets.validPack());
        assertEquals(WRONG_FILE, assets.prepare(null));
        assertEquals("truncated JAR", Files.readString(manual));
        assertEquals("truncated ZIP", Files.readString(assets.pack));
        assertEquals(WRONG_FILE, assets.prepare(() -> { throw new IOException("timeout"); }));
    }

    @Test void noWriteAccessLeavesOtherFilesAlone() throws Exception {
        Files.writeString(game.resolve("ic2"), "unrelated");
        var assets = new LegacyAssets(game);
        assertEquals(DISK_ERROR, assets.prepare(() -> fail("Must not contact network")));
        assertEquals("unrelated", Files.readString(game.resolve("ic2")));
    }

    @Test @EnabledIfEnvironmentVariable(named="IC2_ORIGINAL_JAR", matches=".+")
    void simulateDownloadThenRecoverCacheWithLocalCopy() throws Exception {
        var assets = new LegacyAssets(game);
        byte[] jar = Files.readAllBytes(Path.of(System.getenv("IC2_ORIGINAL_JAR")));
        assertEquals(READY, assets.prepare(() -> jar));
        assertTrue(assets.validPack());
        try (var files = Files.walk(game)) {
            assertEquals(java.util.List.of(assets.pack), files.filter(Files::isRegularFile).toList());
        }
        var stamp = Files.getLastModifiedTime(assets.pack);
        try (var zip = new ZipFile(assets.pack.toFile())) {
            assertEquals(2050, zip.size());
            assertEquals(1494, zip.stream().filter(e -> e.getName().endsWith(".png")).count());
            assertEquals(29, zip.stream().filter(e -> e.getName().endsWith(".png.mcmeta")).count());
            assertEquals(66, zip.stream().filter(e -> e.getName().endsWith(".ogg")).count());
            assertNotNull(zip.getEntry("pack.mcmeta"));
            assertNotNull(zip.getEntry("assets/ic2/sounds.json"));
            assertTrue(zip.stream().noneMatch(e -> e.getName().endsWith(".class")));
            for (var translation : assets.placeholderLanguages().entrySet()) {
                var entry = zip.getEntry("assets/ic2/" + translation.getKey());
                assertNotNull(entry);
                try (var actual = zip.getInputStream(entry)) {
                    var json = actual.readAllBytes();
                    assertEquals(keys(translation.getValue()), keys(json));
                    assertFalse(new String(json, UTF_8).contains("IC² · "));
                }
            }
            for (var entry : zip.stream().filter(e -> e.getName().startsWith("assets/")
                    && !e.getName().startsWith("assets/ic2/lang/")).toList()) {
                try (var actual = zip.getInputStream(entry);
                     var expected = getClass().getResourceAsStream("/" + entry.getName())) {
                    assertNotNull(expected, entry.getName());
                    assertArrayEquals(expected.readAllBytes(), actual.readAllBytes(), entry.getName());
                }
            }
        }
        assertEquals(READY, new LegacyAssets(game).prepare(() -> fail("Cache must work offline")));
        assertEquals(stamp, Files.getLastModifiedTime(assets.pack));
        // 26.4.16 cached media and language overlays. Preserve it until the verified input becomes available again.
        Path previous = game.resolve("old-pack.zip");
        try (var zip = new ZipFile(assets.pack.toFile());
             var out = new ZipOutputStream(Files.newOutputStream(previous))) {
            for (var entry : zip.stream().filter(e -> e.getName().startsWith("assets/") || e.getName().equals("pack.mcmeta")).toList()) {
                out.putNextEntry(new ZipEntry(entry.getName()));
                try (var stream = zip.getInputStream(entry)) { stream.transferTo(out); }
                out.closeEntry();
            }
        }
        Files.move(previous, assets.pack, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        var old = Files.readAllBytes(assets.pack);
        assertEquals(MISSING, assets.prepare(null));
        assertArrayEquals(old, Files.readAllBytes(assets.pack));
        Path manual = assets.folder.resolve("download (1).JAR");
        Files.write(manual, jar);
        assertEquals(READY, new LegacyAssets(game).prepare(() -> fail("Local file takes precedence")));
        assertArrayEquals(jar, Files.readAllBytes(manual));
        assertTrue(assets.validPack());
    }
}
