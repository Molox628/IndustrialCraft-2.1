package ic2.port.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Read the original IC2.ini notation once, before registration. Never rewrite the user's file. */
public final class ExperimentalConfig {
    private static volatile Map<String, String> options = Map.of();

    public static void load(Path configDirectory) {
        Path target = configDirectory.resolve("IC2.ini");
        try (var stream = Objects.requireNonNull(ExperimentalConfig.class.getResourceAsStream("/ic2/general.ini"))) {
            byte[] defaults = stream.readAllBytes();
            Files.createDirectories(configDirectory);
            if (!Files.exists(target)) Files.write(target, defaults, java.nio.file.StandardOpenOption.CREATE_NEW);
            Map<String,String> merged = new HashMap<>(parse(new String(defaults, java.nio.charset.StandardCharsets.UTF_8)));
            merged.putAll(parse(Files.readString(target)));
            if (!"Experimental".equalsIgnoreCase(merged.get("profiles/selected")))
                throw new IllegalArgumentException("IC2 26.4 supports only the Experimental profile in " + target);
            options = Map.copyOf(merged);
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not load " + target, ex);
        }
    }

    static Map<String,String> parse(String input) {
        Map<String,String> result = new LinkedHashMap<>();
        String prefix = "";
        for (String raw : input.lines().toList()) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith(";") || line.startsWith("#")) continue;
            if (line.startsWith("[") && line.endsWith("]")) {
                prefix = line.substring(1, line.length()-1).strip().replaceAll("\\s*/\\s*", "/") + "/";
            } else {
                int split = line.indexOf('=');
                if (split < 1) throw new IllegalArgumentException("Malformed IC2.ini line " + raw);
                result.put(prefix + line.substring(0, split).strip(), line.substring(split + 1).strip());
            }
        }
        return result;
    }

    public static Map<String,String> entries() { return options; }
    public static String text(String key, String fallback) { return options.getOrDefault(key, fallback); }
    public static boolean flag(String key, boolean fallback) {
        return switch (text(key, "").toLowerCase(java.util.Locale.ROOT)) {
            case "true", "yes", "1" -> true;
            case "false", "no", "0" -> false;
            default -> fallback;
        };
    }
    public static double number(String key, double fallback) {
        try {
            double value = Double.parseDouble(text(key, ""));
            return Double.isFinite(value) ? value : fallback;
        } catch (NumberFormatException ex) { return fallback; }
    }
    private ExperimentalConfig() {}
}
