package ic2.port.assets;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Rebuilds the UU resolver graph using the verified INIs. The local index records the Forge
 * node numbering (N), ore/variant aliases (A), recipe ordinals (D), vanilla and other resolver
 * edges (V/R), canner and scrap tables (C/P), recycler exclusions (X), and pattern aliases (M).
 */
public final class UuImport {
    private final Map<String, byte[]> jar;
    private final Map<String, Integer> modern = new HashMap<>();
    private final Map<String, List<String>> configs = new HashMap<>();
    private final Map<String, List<Integer>> ids = new HashMap<>();
    private final Map<String, String> mappings = new TreeMap<>();
    private final StringBuilder graph = new StringBuilder();
    private int nodeCount;

    private UuImport(Map<String, byte[]> jar) { this.jar = jar; }

    public static Map<String, byte[]> convert(Map<String, byte[]> jar) throws IOException {
        return convert(jar, MachineImport.convert(jar));
    }

    static Map<String, byte[]> convert(Map<String, byte[]> jar, Map<String, byte[]> machines) throws IOException {
        try (var in = UuImport.class.getResourceAsStream("/ic2/uu-rules.tsv")) {
            if (in == null) throw new IOException("Missing IC2 resolver index");
            var reader = new UuImport(jar);
            var lines = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
            reader.build(lines, machines);
            return Map.of("ic2/uu-graph.tsv", reader.graph.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
            throw new IOException("Invalid IC2 UU input", e);
        }
    }

    private void build(List<String> lines, Map<String, byte[]> machines) throws IOException {
        nodeCount = Integer.parseInt(lines.getFirst());
        graph.append(nodeCount).append('\n');
        for (int id = 0; id < nodeCount; id++) {
            String line = lines.get(id + 1);
            String[] node = line.split("\t", -1);
            if (node.length != 4 || !node[0].equals("N")) throw new IOException("Missing UU node " + id);
            graph.append(line).append('\n');
            ids.computeIfAbsent(node[1] + "@" + node[2], unused -> new ArrayList<>()).add(id);
            ids.computeIfAbsent(node[1] + "@*", unused -> new ArrayList<>()).add(id);
            if (!node[3].isEmpty()) modern.put(node[3], id);
            if (!node[3].isEmpty()) mappings.put(node[3], "M\t" + node[3] + "\t" + id + "\t" + node[3]);
        }
        int cursor = nodeCount + 1;
        while (lines.get(cursor).startsWith("A\t")) {
            var alias = lines.get(cursor++).split("\t", -1);
            ids.put(alias[1], alias[2].isEmpty() ? List.of() :
                    java.util.Arrays.stream(alias[2].split(",")).map(Integer::parseInt).toList());
        }
        for (String row : config("uu_scan_values")) seed(row);
        boolean predefined = false;
        for (String row : config("general")) {
            if (row.startsWith("[")) predefined = row.equals("[balance / uu-values / predefined]");
            else if (predefined) seed(row);
        }
        for (; cursor < lines.size(); cursor++) {
            String line = lines.get(cursor);
            String[] fields = line.split("\t", -1);
            switch (fields[0]) {
                case "M" -> mappings.put(fields[1], line);
                case "V", "R" -> graph.append(line).append('\n');
                case "C" -> canner(machines);
                case "P" -> scrap(machines);
                case "D" -> recipe(fields[1], Integer.parseInt(fields[2]));
                case "X" -> {
                    var excluded = Set.of(fields[4].split(","));
                    String group = IntStream.range(0, nodeCount).mapToObj(Integer::toString)
                            .filter(id -> !excluded.contains(id)).map(id -> id + ":" + fields[3])
                            .collect(Collectors.joining(","));
                    graph.append("S\t").append(fields[1]).append('\t').append(fields[2])
                            .append('\t').append(group).append('\n');
                }
                default -> throw new IOException("Unknown UU rule on line " + (cursor + 1));
            }
        }
        for (String row : mappings.values()) graph.append(row).append('\n');
    }

    private int node(String item) throws IOException {
        Integer id = modern.get(item);
        if (id == null) throw new IOException("Unmapped UU item " + item);
        return id;
    }

    private static List<String[]> table(Map<String, byte[]> machines, String name) throws IOException {
        byte[] data = machines.get("ic2/" + name + ".tsv");
        if (data == null) throw new IOException("Missing UU input " + name);
        return new String(data, StandardCharsets.UTF_8).lines().map(line -> line.split("\t", -1)).toList();
    }

    private String stack(String key) throws IOException {
        int marker = key.lastIndexOf('*');
        return node(key.substring(0, marker)) + ":" + key.substring(marker + 1);
    }

    private void canner(Map<String, byte[]> machines) throws IOException {
        for (String[] recipe : table(machines, "machine-recipes")) {
            if (recipe[1].equals("canner")) {
                graph.append("R\t0.0\t").append(stack(recipe[5])).append('\t')
                        .append(stack(recipe[4])).append('\t').append(stack(recipe[3])).append('\n');
            }
        }
    }

    private void scrap(Map<String, byte[]> machines) throws IOException {
        var rows = table(machines, "scrapbox");
        int total = rows.stream().mapToInt(row -> Integer.parseInt(row[1])).sum();
        int box = node("ic2:scrap_box");
        // The reference sorts the input quantity lexically before the output stack.
        record Drop(String boxes, int item) {}
        var drops = new ArrayList<Drop>();
        for (String[] row : rows) {
            int weight = Integer.parseInt(row[1]);
            if (weight <= 0) throw new IOException("Invalid scrap weight");
            drops.add(new Drop(Long.toString(Math.round((double) total / weight)), node(row[0])));
        }
        drops.sort(Comparator.comparing(Drop::boxes).thenComparingInt(Drop::item));
        for (var drop : drops) {
            graph.append("R\t1.0\t").append(drop.item).append(":1\t").append(box)
                    .append(':').append(drop.boxes).append('\n');
        }
    }

    private List<String> config(String file) throws IOException {
        var cached = configs.get(file);
        if (cached != null) return cached;
        String path = "assets/ic2/config/" + file + ".ini";
        byte[] data = jar.get(path);
        if (data == null) throw new IOException("Missing " + path);
        var lines = new String(data, StandardCharsets.UTF_8).lines().map(String::strip)
                .filter(line -> !line.isEmpty() && !line.startsWith(";")).toList();
        configs.put(file, lines);
        return lines;
    }

    private List<Integer> resolve(String key) throws IOException {
        List<Integer> result = ids.get(key);
        if (result == null) result = ids.get(key + "@0");
        if (result == null) throw new IOException("Unmapped UU ingredient " + key);
        return result;
    }

    private void seed(String line) throws IOException {
        String[] parts = line.split("=", 2);
        String name = parts[0].strip();
        List<Integer> nodes = resolve(name.replace("IC2:", "ic2:"));
        if (nodes.size() != 1) throw new IOException("Ambiguous UU basis " + name);
        double value = Double.parseDouble(parts[1].strip());
        if (!(value > 0) || !Double.isFinite(value)) throw new IOException("Invalid UU basis " + name);
        BigDecimal price = BigDecimal.valueOf(value);
        graph.append("B\t").append(nodes.getFirst()).append('\t').append(name).append('\t')
                .append(price.setScale(Math.max(price.scale(), 1)).toPlainString()).append('\n');
    }

    private static void count(Map<String, Integer> items, String word) {
        if (word.isEmpty() || word.startsWith("@")) return;
        int marker = word.lastIndexOf('*');
        int amount = 1;
        if (marker >= 0 && marker < word.length() - 1) {
            amount = Integer.parseInt(word.substring(marker + 1));
            word = word.substring(0, marker);
        }
        items.merge(word, amount, Integer::sum);
    }

    private record Ingredient(List<Integer> nodes, int count) {
        int first() { return nodes.isEmpty() ? Integer.MAX_VALUE : nodes.getFirst(); }
    }

    private void recipe(String file, int ordinal) throws IOException {
        var words = config(file).get(ordinal - 1).split("=", 2);
        var input = new HashMap<String, Integer>();
        var groups = new ArrayList<Ingredient>();
        String left = words[0].strip();
        if (file.equals("shaped_recipes")) {
            String[] shape = left.split("\"", 3);
            var keys = new HashMap<Character, String>();
            for (String key : shape[2].strip().split("\\s+")) keys.put(key.charAt(0), key.substring(2));
            int filled = 0;
            for (char ch : shape[1].toCharArray()) {
                if (ch == ' ' || ch == '|') continue;
                String word = keys.get(ch);
                if (word == null) throw new IOException("Unbound symbol in UU recipe " + ordinal);
                count(input, word);
                filled++;
            }
            // The resolver retains one empty alternative for unused positions in the 3x3 grid.
            if (filled < 9) groups.add(new Ingredient(List.of(), 0));
        } else {
            for (String word : left.split("\\s+")) count(input, word);
        }
        var outputs = new HashMap<String, Integer>();
        for (String word : words[1].strip().split("\\s+")) count(outputs, word);
        var amounts = new TreeMap<Integer, Integer>();
        for (var entry : outputs.entrySet()) {
            for (int id : resolve(entry.getKey())) amounts.merge(id, entry.getValue(), Integer::sum);
        }
        graph.append(file.endsWith("_recipes") ? "I\t1.0\t" : "I\t14.0\t");
        graph.append(amounts.entrySet().stream().map(e -> e.getKey() + ":" + e.getValue())
                .collect(Collectors.joining(",")));
        for (var entry : input.entrySet()) {
            groups.add(new Ingredient(resolve(entry.getKey()), entry.getValue()));
        }
        groups.sort(Comparator.comparingInt(Ingredient::first));
        for (var group : groups) {
            graph.append('\t');
            for (int k = 0; k < group.nodes.size(); k++) {
                if (k != 0) graph.append(',');
                graph.append(group.nodes.get(k)).append(':').append(group.count);
            }
        }
        graph.append('\n');
    }
}
