package ic2.port.logic;

import ic2.port.assets.LayoutImport;
import ic2.port.logic.Guidef.Layout;
import ic2.port.logic.Guidef.Slot;
import ic2.port.logic.Guidef.Widget;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.w3c.dom.Element;
import static org.junit.jupiter.api.Assertions.*;

/** Compare all fields and both ordered lists with the previous, XML-based layout reader. */
final class GuidefTableTest {
    private final Map<String, int[]> groups = new HashMap<>();
    private final List<Slot> slots = new ArrayList<>();
    private final List<Widget> widgets = new ArrayList<>();
    private int inventoryX = -1, inventoryY = -1;
    private boolean title = true;

    @EnabledIfEnvironmentVariable(named = "IC2_ORIGINAL_JAR", matches = ".+")
    @Test void allReferenceMenusMatch() throws Exception {
        var folder = Path.of(getClass().getResource("/assets/ic2/guidef").toURI());
        try (var entries = Files.list(folder)) {
            var files = entries.filter(f -> f.toString().endsWith(".xml")).sorted().toList();
            assertEquals(31, files.size());
            var source = new HashMap<String, byte[]>();
            for (var path : files) {
                source.put("assets/ic2/guidef/" + path.getFileName(), Files.readAllBytes(path));
                new GuidefTableTest().compare(path);
            }
            try (var table = getClass().getResourceAsStream("/ic2/guidef.tsv")) {
                assertNotNull(table, "Missing private test fixture");
                assertArrayEquals(LayoutImport.convert(source).get("ic2/guidef.tsv"), table.readAllBytes());
            }
        }
    }

    private void compare(Path path) throws Exception {
        String machine = path.getFileName().toString().replace(".xml", "");
        var factory = DocumentBuilderFactory.newDefaultInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        var root = factory.newDocumentBuilder().parse(path.toFile()).getDocumentElement();
        // Distinct, non-contiguous save indices detect swaps of slot groups and grid offsets.
        var nodes = root.getElementsByTagName("*");
        for (int i = 0; i < nodes.getLength(); i++) {
            var node = (Element) nodes.item(i);
            if (!node.getTagName().equals("slot") && !node.getTagName().equals("slotgrid")) continue;
            var name = node.getAttribute("name");
            int size = switch (name) {
                case "content" -> 54;
                case "fuel" -> machine.equals("rt_generator") ? 6 : 1;
                case "output" -> switch (machine) {
                    case "centrifuge", "ore_washing_plant" -> 3;
                    case "blast_furnace" -> 2;
                    default -> 1;
                };
                case "upgrade" -> switch (machine) {
                    case "blast_furnace", "induction_furnace" -> 2;
                    case "reactor_fluid_port" -> 1;
                    default -> 4;
                };
                default -> 1;
            };
            int base = 100 * i;
            groups.put(name, IntStream.range(0, size).map(j -> base + 1 + j * 3).toArray());
        }
        children(root);
        var expected = new Layout(number(root,"width",176), number(root,"height",166),
                inventoryX, inventoryY, title, slots, widgets);
        assertEquals(expected, Guidef.load(machine, groups), machine);
    }

    private static int number(Element node, String key, int fallback) {
        return node.hasAttribute(key) ? Integer.parseInt(node.getAttribute(key)) : fallback;
    }

    private void children(Element parent) {
        for (var child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (!(child instanceof Element node)) continue;
            String type = node.getTagName().toLowerCase(Locale.ROOT);
            String name = node.getAttribute("name"), style = node.getAttribute("style");
            int x = number(node,"x",0), y = number(node,"y",0);
            switch (type) {
                case "environment" -> { if ("game".equals(name)) children(node); }
                case "tooltip", "only" -> children(node);
                case "playerinventory" -> {
                    inventoryX = x + 1;
                    inventoryY = y + 1;
                    title = !"false".equals(node.getAttribute("title"));
                }
                case "slot", "slotgrid" -> {
                    int[] group = groups.get(name);
                    if (group == null) throw new IllegalArgumentException("Unknown slot group " + name);
                    int offset = number(node, "slot".equals(type) ? "index" : "offset", 0);
                    int size = "slot".equals(type) ? 1 : group.length - offset;
                    int rows = number(node, "rows", 0);
                    int cols = number(node, "cols", rows > 0 ? Math.ceilDiv(size, rows) : size);
                    if (rows == 0) rows = Math.ceilDiv(size, cols);
                    if (offset < 0 || size <= 0 || size + offset > group.length || rows * cols < size)
                        throw new IllegalArgumentException("Invalid grid " + name);
                    boolean vertical = Boolean.parseBoolean(node.getAttribute("vertical"));
                    int margin = switch (style) { case "large" -> 5; case "plain" -> 0; default -> 1; };
                    int step = 16 + 2 * margin + number(node,"spacing",0);
                    for (int i = 0; i < size; i++) {
                        int col = vertical ? i / rows : i % cols, row = vertical ? i % rows : i / cols;
                        slots.add(new Slot(name, group[offset + i], x + margin + col * step, y + margin + row * step, style));
                    }
                }
                case "gauge", "energygauge", "fluidtank", "fluidslot", "button" ->
                    widgets.add(new Widget(type, name, style, x, y, number(node,"width",0),
                            number(node,"height",0), node.getAttribute("event")));
            }
        }
    }
}
