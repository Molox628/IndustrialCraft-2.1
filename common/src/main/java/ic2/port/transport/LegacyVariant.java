package ic2.port.transport;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Restore the Item / metadata distinction that Minecraft removed when flattening the registries. */
public record LegacyVariant(String family, int meta, String tag) {
    private static final Map<String, LegacyVariant> VARIANTS = read();
    private static Map<String, LegacyVariant> read() {
        var result = new HashMap<String, LegacyVariant>();
        // The table uses "terracotta" for the 16 colours of stained_hardened_clay.
        // Uncoloured terracotta was a separate item even with metadata checks off.
        result.put("minecraft:terracotta", new LegacyVariant("minecraft:hardened_clay", 0, ""));
        try (var reader = new BufferedReader(new InputStreamReader(Objects.requireNonNull(
                LegacyVariant.class.getResourceAsStream("/ic2/advanced-meta.tsv")), StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null;) {
                var parts = line.split("\t", -1);
                if (parts.length != 4 || result.put(parts[0],
                        new LegacyVariant(parts[1], Integer.parseInt(parts[2]), parts[3])) != null)
                    throw new IllegalStateException("Invalid upgrade metadata row " + line);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return Map.copyOf(result);
    }
    public static int electricMetadata(int charge, int capacity) {
        return capacity <= 0 ? 0 : 26 - (int)(Math.clamp(charge, 0, capacity) / (double)capacity * 26.0);
    }
    public static LegacyVariant of(String id, int fallback) {
        LegacyVariant mapped = VARIANTS.get(id);
        return mapped == null ? new LegacyVariant(id, fallback, "") : mapped;
    }
}
