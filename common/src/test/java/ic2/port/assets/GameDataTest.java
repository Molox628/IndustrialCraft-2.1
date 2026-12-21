package ic2.port.assets;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static ic2.port.assets.LegacyAssets.Result.*;
import static org.junit.jupiter.api.Assertions.*;

final class GameDataTest {
    @TempDir Path home;

    @Test void emptyOrPartialInputsCannotStartAServer() throws Exception {
        var server = LegacyAssets.server(home);
        assertEquals(MISSING, server.prepare(null));
        assertNull(server.snapshot());
        Files.write(server.folder.resolve("incomplete.jar"), new byte[2]);
        assertEquals(WRONG_FILE, server.prepare(null));
        assertFalse(Files.exists(server.pack));
        assertNull(server.snapshot());
        assertThrows(IOException.class, () -> CraftingImport.convert(Map.of()));
        assertThrows(IOException.class, () -> MachineImport.convert(Map.of()));
        assertThrows(IOException.class, () -> LayoutImport.convert(Map.of()));
    }

    @Test @RequiresImport void clientAndServerHaveExactlyTheSameData() throws Exception {
        byte[] bytes = Files.readAllBytes(Path.of(System.getenv("IC2_ORIGINAL_JAR")));
        var server = LegacyAssets.server(home);
        var client = new LegacyAssets(home);
        assertEquals(READY, client.prepare(() -> bytes));
        assertEquals(READY, server.prepare(() -> bytes));
        assertNotEquals(client.pack, server.pack);
        var a = server.snapshot();
        var b = client.snapshot();
        assertEquals(457, a.paths().size());
        assertEquals(451, a.paths().stream().filter(p -> p.startsWith(GameData.RECIPE)).count());
        assertEquals(a.paths(), b.paths());
        try (var archive = new ZipFile(server.pack.toFile())) {
            assertEquals(457, archive.size());
            for (String name : a.paths()) {
                assertTrue(name.endsWith(".tsv") || name.endsWith(".json"));
                try (var serverData = a.open(name); var clientData = b.open(name);
                     var fixture = getClass().getResourceAsStream("/" + name)) {
                    byte[] contents = serverData.readAllBytes();
                    assertArrayEquals(contents, clientData.readAllBytes(), name);
                    assertArrayEquals(contents, fixture.readAllBytes(), name);
                }
            }
        }
        assertNull(a.open("assets/ic2/sounds.json"));
        assertNull(a.open("../ic2/guidef.tsv"));
    }

    @Test @RequiresImport void oneChangedSlotRejectsTheWholeCacheAndCanBeRecovered() throws Exception {
        byte[] bytes = Files.readAllBytes(Path.of(System.getenv("IC2_ORIGINAL_JAR")));
        var first = LegacyAssets.server(home);
        assertEquals(READY, first.prepare(() -> bytes));
        var data = first.snapshot();
        var original = Files.readAllBytes(first.pack);
        try (var zip = new ZipOutputStream(Files.newOutputStream(first.pack))) {
            for (String name : data.paths()) {
                zip.putNextEntry(new ZipEntry(name));
                try (var stream = data.open(name)) {
                    byte[] entry = stream.readAllBytes();
                    if (name.equals("ic2/guidef.tsv")) entry[entry.length - 3] ^= 1;
                    zip.write(entry);
                }
                zip.closeEntry();
            }
        }
        var server = LegacyAssets.server(home);
        assertEquals(MISSING, server.prepare(null));
        assertNull(server.snapshot());
        Files.write(server.folder.resolve(LegacyAssets.FILENAME), bytes);
        assertEquals(READY, server.prepare(() -> fail("must prefer the local file")));
        assertArrayEquals(original, Files.readAllBytes(server.pack));
        assertTrue(server.validPack());
    }
}
