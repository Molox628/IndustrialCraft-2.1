package ic2.port.assets;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

/** Rebuilds the two language overlays from the verified release. Only keys and byte ranges ship. */
final class LegacyTranslations {
    static final List<String> LOCALES = List.of("en_us", "ru_ru");
    private static final int MAX_SOURCE = 256 * 1024;
    record Output(String path, int size, String hash) {}
    private final Map<String, Output> outputs = new LinkedHashMap<>();
    private final Map<String, List<String[]>> rules = new LinkedHashMap<>();
    private final Map<String, Integer> inputs = new HashMap<>();

    LegacyTranslations(byte[] manifest) throws IOException {
        for (String locale : LOCALES) {
            rules.put(locale, new ArrayList<>());
            inputs.put(properties(locale), MAX_SOURCE);
        }
        for (String line : new String(manifest, StandardCharsets.UTF_8).lines().toList()) {
            String[] f = line.split("\t");
            if (f[0].equals("#cache") && f.length == 4 && LOCALES.contains(f[1])) {
                outputs.put(f[1], new Output("assets/ic2/lang/" + f[1] + ".json", Integer.parseInt(f[2]), f[3]));
                continue;
            }
            if (line.startsWith("#")) continue;
            if (f.length < 4 || f.length > 6 || !rules.containsKey(f[0]) || !f[1].matches("[A-Za-z0-9_.-]+"))
                throw new IOException("Invalid language entry");
            if (f[2].equals("bytes")) {
                if (f.length != 6 || !f[3].matches("ic2/core/[a-zA-Z0-9_/]+\\.class"))
                    throw new IOException("Invalid language source");
                int offset = Integer.parseInt(f[4]), length = Integer.parseInt(f[5]);
                if (offset < 2 || offset > MAX_SOURCE || length < 1 || length > 512)
                    throw new IOException("Invalid language range");
                inputs.merge(f[3], offset + length, Math::max);
            } else if (!LOCALES.contains(f[2]) || f.length == 6 && !LOCALES.contains(f[4])) {
                throw new IOException("Unknown language");
            }
            rules.get(f[0]).add(f);
        }
        if (!outputs.keySet().equals(rules.keySet()) || rules.values().stream().anyMatch(List::isEmpty))
            throw new IOException("Missing IC2 language manifest");
    }

    Iterable<Output> outputs() { return outputs.values(); }
    Map<String, Integer> inputs() { return Map.copyOf(inputs); }

    private static String properties(String locale) {
        return "assets/ic2/lang_ic2/" + locale + ".properties";
    }

    // These 1.12 files use UTF-8 with literal values after the first equals sign.
    private static Map<String,String> readProperties(byte[] source) throws IOException {
        if (source == null || source.length > MAX_SOURCE) throw new IOException("Missing language data");
        Map<String,String> values = new HashMap<>();
        for (String line : new String(source, StandardCharsets.UTF_8).lines().toList()) {
            int delimiter = line.indexOf('=');
            if (delimiter > 0 && !line.startsWith("#"))
                values.put(line.substring(0, delimiter).strip(), line.substring(delimiter + 1).strip());
        }
        return values;
    }

    private static String value(String[] f, Map<String, Map<String, String>> labels, Map<String, byte[]> data)
            throws IOException {
        if (f[2].equals("bytes")) {
            // A few 1.12 tooltips were constants, never properties. Read their pinned UTF-8 spans only.
            byte[] bytes = data.get(f[3]);
            int start = Integer.parseInt(f[4]), size = Integer.parseInt(f[5]);
            if (bytes == null || start + size > bytes.length || (bytes[start - 2] & 255) * 256
                    + (bytes[start - 1] & 255) != size) throw new IOException("Invalid tooltip range");
            return new String(bytes, start, size, StandardCharsets.UTF_8);
        }
        String text = labels.get(f[2]).get(f[3]);
        if (text == null) throw new IOException("Unknown language key");
        if (f.length == 4) return text;
        if (f.length == 5) return switch (f[4]) {
            case "bucket" -> f[0].equals("ru_ru") ? "Ведро — " + text : text + " Bucket";
            case "space" -> text + " ";
            default -> throw new IOException("Invalid language operation");
        };
        String argument = labels.get(f[4]).get(f[5]);
        if (argument == null || !text.contains("%1$s")) throw new IOException("Invalid seed template");
        return text.replace("%1$s", argument);
    }

    private static String field(String key, String value) throws IOException {
        if (value.chars().anyMatch(c -> c < 32)) throw new IOException("Unsupported language control character");
        return "\"" + key + "\":\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    void translate(Map<String, byte[]> data) throws IOException {
        Map<String, Map<String, String>> labels = new HashMap<>();
        for (String locale : LOCALES) labels.put(locale, readProperties(data.get(properties(locale))));
        for (String locale : LOCALES) {
            var json = new StringJoiner(",", "{", "}");
            for (String[] f : rules.get(locale)) json.add(field(f[1], value(f, labels, data)));
            data.put(outputs.get(locale).path(), json.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    /** Pending pack only. Show readable registry identifiers instead of untranslated keys. */
    Map<String, byte[]> placeholders() throws IOException {
        Map<String, byte[]> result = new HashMap<>();
        for (String locale : LOCALES) {
            var json = new StringJoiner(",", "{", "}");
            for (String[] f : rules.get(locale)) {
                String id = f[1].substring(f[1].lastIndexOf('.') + 1).replace('_', ' ');
                json.add(field(f[1], "IC² · " + id));
            }
            result.put("lang/" + locale + ".json", json.toString().getBytes(StandardCharsets.UTF_8));
        }
        return result;
    }
}
