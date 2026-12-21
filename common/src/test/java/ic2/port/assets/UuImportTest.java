package ic2.port.assets;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

final class UuImportTest {
    private static final String PREFIX = "assets/ic2/config/";

    private static Map<String, byte[]> inputs() throws IOException {
        var data = new HashMap<String, byte[]>();
        var sizes = new HashMap<String, Integer>();
        try (var stream = UuImportTest.class.getResourceAsStream("/ic2/uu-rules.tsv")) {
            assertNotNull(stream);
            for (String line : new String(stream.readAllBytes(), UTF_8).lines().toList()) {
                assertFalse(line.startsWith("I\t") || line.startsWith("B\t"));
                if (!line.startsWith("D\t")) continue;
                String[] ref = line.split("\t");
                sizes.merge(ref[1], Integer.parseInt(ref[2]), Math::max);
            }
        }
        sizes.forEach((file, count) -> {
            String input = file.equals("shaped_recipes") ? "\"AA\" A:minecraft:dirt" : "minecraft:dirt*2";
            String recipe = input + " = minecraft:stone*3\n";
            data.put(PREFIX + file + ".ini", ("; skipped\n\n" + recipe.repeat(count)).getBytes(UTF_8));
        });
        data.put(PREFIX + "uu_scan_values.ini", "minecraft:dirt = 4.03E9\n".getBytes(UTF_8));
        data.put(PREFIX + "general.ini", """
                [balance / uu-values / predefined]
                minecraft:stone = 42
                [other]
                minecraft:stone = 50
                """.getBytes(UTF_8));
        return data;
    }

    private static Map<String, byte[]> machines() {
        return Map.of("ic2/machine-recipes.tsv", """
                1\tcanner\t0\tminecraft:dirt*2\tminecraft:stone*1\tminecraft:stick*3\t0
                """.getBytes(UTF_8),
                "ic2/scrapbox.tsv", "minecraft:dirt\t2\nminecraft:stone\t1\n".getBytes(UTF_8));
    }

    @Test void recipesResolveFromInputsAndRetainAnEmptyGridAlternative() throws Exception {
        var data = inputs();
        var result = UuImport.convert(Map.copyOf(data), machines());
        assertEquals(1, result.size());
        var rows = new String(result.get("ic2/uu-graph.tsv"), UTF_8).lines().toList();
        int dirt = rows.indexOf("N\tminecraft:dirt\t0\tminecraft:dirt") - 1;
        int stone = rows.indexOf("N\tminecraft:stone\t0\tminecraft:stone") - 1;
        int stick = rows.indexOf("N\tminecraft:stick\t0\tminecraft:stick") - 1;
        int box = rows.indexOf("N\tic2:crafting\t24\tic2:scrap_box") - 1;
        assertTrue(dirt >= 0 && stone >= 0 && stick >= 0 && box >= 0);
        assertTrue(rows.contains("R\t0.0\t" + stick + ":3\t" + stone + ":1\t" + dirt + ":2"));
        assertTrue(rows.contains("R\t1.0\t" + dirt + ":1\t" + box + ":2"));
        assertTrue(rows.contains("R\t1.0\t" + stone + ":1\t" + box + ":3"));
        assertTrue(rows.contains("B\t" + dirt + "\tminecraft:dirt\t4030000000.0"));
        assertTrue(rows.contains("B\t" + stone + "\tminecraft:stone\t42.0"));
        assertEquals(2, rows.stream().filter(row -> row.startsWith("B\t")).count());
        String quantities = "\t" + stone + ":3\t" + dirt + ":2";
        assertEquals(345, rows.stream().filter(row -> row.equals("I\t1.0" + quantities + "\t")).count());
        assertEquals(74, rows.stream().filter(row -> row.equals("I\t1.0" + quantities)).count());
        assertEquals(266, rows.stream().filter(row -> row.equals("I\t14.0" + quantities)).count());
    }

    @Test void conversionRejectsMissingSourcesAndUnknownInputs() throws Exception {
        assertThrows(IOException.class, () -> UuImport.convert(Map.of(), machines()));
        var data = inputs();
        data.put(PREFIX + "uu_scan_values.ini", "other:unmapped = 1.0".getBytes(UTF_8));
        assertThrows(IOException.class, () -> UuImport.convert(data, machines()));
        var incomplete = inputs();
        incomplete.put(PREFIX + "shaped_recipes.ini", new byte[0]);
        assertThrows(IOException.class, () -> UuImport.convert(incomplete, machines()));
    }

    @Test @EnabledIfEnvironmentVariable(named="IC2_ORIGINAL_JAR", matches=".+")
    void allResolverRowsMatchThePrivateFixture() throws Exception {
        var data = new HashMap<String, byte[]>();
        try (var zip = new ZipFile(Path.of(System.getenv("IC2_ORIGINAL_JAR")).toFile())) {
            for (var file : zip.stream().filter(entry -> GameData.source(entry.getName())).toList()) {
                try (var stream = zip.getInputStream(file)) {
                    data.put(file.getName(), stream.readAllBytes());
                }
            }
        }
        byte[] graph = UuImport.convert(data).get("ic2/uu-graph.tsv");
        try (var expected = getClass().getResourceAsStream("/ic2/uu-graph.tsv")) {
            assertNotNull(expected, "Missing private test fixture");
            assertArrayEquals(expected.readAllBytes(), graph);
        }
        var rows = new String(graph, UTF_8).lines().toList();
        assertEquals(131, rows.stream().filter(row -> row.startsWith("B\t")).count());
        assertEquals(685, rows.stream().filter(row -> row.startsWith("I\t")).count());
        assertEquals(1044, rows.stream().filter(row -> row.startsWith("M\t")).count());
    }
}
