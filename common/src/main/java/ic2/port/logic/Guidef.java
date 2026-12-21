package ic2.port.logic;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Classpath layouts shared by the dedicated server and client. Resource packs can replace the
 * sprites, but cannot reorder network slots. Slot groups map 1.12 names to the existing save IDs.
 */
public final class Guidef {
    public record Widget(String type, String name, String style, int x, int y, int width, int height, String event) {}
    public record Slot(String group, int index, int x, int y, String style) {}
    public record Layout(int width, int height, int inventoryX, int inventoryY, boolean inventoryTitle,
                         List<Slot> slots, List<Widget> widgets) {}

    private Guidef() {}

    // The import has already applied slot margins on both sides of the connection.
    private static final Map<String, List<String[]>> TABLE = readTable();

    private static Map<String, List<String[]>> readTable() {
        var result = new HashMap<String, List<String[]>>();
        var source = ic2.port.assets.GameData.table("guidef.tsv");
        if (source == null) throw new IllegalStateException("Missing /ic2/guidef.tsv");
        try (var reader = new BufferedReader(new InputStreamReader(source, StandardCharsets.UTF_8))) {
            List<String[]> rows = null;
            for (String line; (line = reader.readLine()) != null;) {
                if (line.startsWith("#") || line.isBlank()) continue;
                var fields = line.split("\t", -1);
                if (fields[0].equals("panel")) {
                    rows = new ArrayList<>();
                    if (result.put(fields[1], rows) != null)
                        throw new IllegalStateException("Duplicate IC2 guidef " + fields[1]);
                }
                if (rows == null) throw new IllegalStateException("Missing panel in /ic2/guidef.tsv");
                rows.add(fields);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Unreadable /ic2/guidef.tsv", e);
        }
        return Map.copyOf(result);
    }

    public static Layout load(String machine, Map<String, int[]> groups) {
        if (!machine.matches("[a-z0-9_]+")) throw new IllegalArgumentException(machine);
        var rows = TABLE.get(machine);
        if (rows == null) throw new IllegalStateException("Missing IC2 guidef " + machine);
        var slots = new ArrayList<Slot>();
        var widgets = new ArrayList<Widget>();
        try {
            for (int i = 1; i < rows.size(); i++) {
                var row = rows.get(i);
                switch (row[0]) {
                    case "slot", "slotgrid" -> bind(row, groups.get(row[1]), slots);
                    case "gauge", "energygauge", "fluidtank", "fluidslot", "button" ->
                        widgets.add(new Widget(row[0], row[1], row[2], number(row,4), number(row,5),
                                number(row,6), number(row,7), row[3]));
                    default -> throw new IllegalArgumentException("Unknown menu entry " + row[0]);
                }
            }
            var panel = rows.getFirst();
            return new Layout(number(panel,2), number(panel,3), number(panel,4), number(panel,5),
                    Boolean.parseBoolean(panel[6]), List.copyOf(slots), List.copyOf(widgets));
        } catch (IndexOutOfBoundsException | IllegalArgumentException e) {
            throw new IllegalStateException("Invalid IC2 guidef " + machine, e);
        }
    }

    private static int number(String[] row, int column) { return Integer.parseInt(row[column]); }

    private static void bind(String[] row, int[] group, List<Slot> slots) {
        String name = row[1], style = row[2];
        if (group == null) throw new IllegalArgumentException("Unknown slot group " + name);
        int x = number(row,3), y = number(row,4), offset = number(row,5);
        if (offset < 0 || offset >= group.length) throw new IllegalArgumentException("Invalid slot " + name);
        if (row[0].equals("slot")) {
            slots.add(new Slot(name, group[offset], x, y, style));
            return;
        }
        int size = group.length - offset;
        int rows = number(row,6), cols = number(row,7), step = number(row,8);
        boolean vertical = Boolean.parseBoolean(row[9]);
        if (cols == 0) cols = rows > 0 ? Math.ceilDiv(size, rows) : size;
        if (rows == 0) rows = Math.ceilDiv(size, cols);
        if (rows * cols < size) throw new IllegalArgumentException("Invalid grid " + name);
        for (int i = 0; i < size; i++) {
            int col = vertical ? i / rows : i % cols, line = vertical ? i % rows : i / cols;
            slots.add(new Slot(name, group[offset + i], x + col * step, y + line * step, style));
        }
    }
}
