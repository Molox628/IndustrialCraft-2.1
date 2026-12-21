package ic2.port.assets;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/** Compiles the panels used by the port from verified, in-memory JAR entries. */
public final class LayoutImport {
    // The original release also contains panels for different modes and unused devices.
    static final List<String> PANELS = List.of(
            "blast_furnace", "block_cutter", "centrifuge", "coke_kiln", "coke_kiln_grate", "coke_kiln_hatch",
            "compressor", "electric_furnace", "extractor", "generator", "geo_generator", "induction_furnace",
            "iron_furnace", "kinetic_generator", "macerator", "mass_fabricator", "metal_former", "nuke",
            "ore_washing_plant", "personal_chest", "reactor_fluid_port", "recycler", "rt_generator",
            "semifluid_generator", "solar_generator", "solid_canner", "solid_heat_generator",
            "steam_repressurizer", "stirling_generator", "water_generator", "wind_generator");

    private LayoutImport() {}

    public static Map<String, byte[]> convert(Map<String, byte[]> jar) throws IOException {
        var parser = parser();
        var table = new StringBuilder("""
                # panel id width height inventoryX inventoryY title
                # slot group style x y index
                # slotgrid group style x y offset rows columns step vertical
                # widget-type name style event x y width height
                """);
        for (String id : PANELS) {
            String path = "assets/ic2/guidef/" + id + ".xml";
            byte[] data = jar.get(path);
            if (data == null) throw new IOException("Missing " + path);
            try {
                var root = parser.parse(new ByteArrayInputStream(data)).getDocumentElement();
                if (!root.getTagName().equals("gui")) throw new IOException("Expected gui in " + path);
                var panel = new Panel();
                panel.visit(root);
                if (panel.inventory == null) throw new IOException("Missing player inventory in " + path);
                row(table, "panel", id, number(root, "width", 176), number(root, "height", 166),
                        number(panel.inventory, "x", 0) + 1, number(panel.inventory, "y", 0) + 1,
                        flag(panel.inventory, "title", true));
                table.append(panel.rows);
            } catch (SAXException | IllegalArgumentException e) {
                throw new IOException("Invalid IC2 panel " + path, e);
            }
        }
        return Map.of("ic2/guidef.tsv", table.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static DocumentBuilder parser() throws IOException {
        try {
            var factory = DocumentBuilderFactory.newDefaultInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            var parser = factory.newDocumentBuilder();
            parser.setErrorHandler(new DefaultHandler());
            return parser;
        } catch (ParserConfigurationException | IllegalArgumentException e) {
            throw new IOException("Unable to configure XML layout reader", e);
        }
    }

    private static int number(Element node, String key, int fallback) {
        return node.hasAttribute(key) ? Integer.parseInt(node.getAttribute(key)) : fallback;
    }

    private static boolean flag(Element node, String key, boolean fallback) {
        if (!node.hasAttribute(key)) return fallback;
        return switch (node.getAttribute(key)) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException("Invalid boolean " + key);
        };
    }

    private static void row(StringBuilder output, Object... fields) {
        for (int i = 0; i < fields.length; i++) {
            String value = fields[i].toString();
            if (value.indexOf('\t') >= 0 || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0)
                throw new IllegalArgumentException("Invalid control character in panel field");
            if (i > 0) output.append('\t');
            output.append(value);
        }
        output.append('\n');
    }

    private static final class Panel {
        private Element inventory;
        private final StringBuilder rows = new StringBuilder();

        private void visit(Element parent) {
            for (var child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
                if (!(child instanceof Element node)) continue;
                String tag = node.getTagName().toLowerCase(Locale.ROOT);
                String name = node.getAttribute("name");
                String style = node.getAttribute("style");
                int x = number(node, "x", 0), y = number(node, "y", 0);
                switch (tag) {
                    case "only", "tooltip" -> visit(node);
                    case "environment" -> {
                        if (name.equals("game")) visit(node);
                    }
                    case "playerinventory" -> {
                        if (inventory != null) throw new IllegalArgumentException("Duplicate player inventory");
                        inventory = node;
                    }
                    case "slot", "slotgrid" -> {
                        int margin = switch (style) { case "large" -> 5; case "plain" -> 0; default -> 1; };
                        if (tag.equals("slot")) {
                            row(rows, tag, name, style, x + margin, y + margin, number(node, "index", 0));
                        } else {
                            row(rows, tag, name, style, x + margin, y + margin, number(node, "offset", 0),
                                    number(node, "rows", 0), number(node, "cols", 0),
                                    16 + 2 * margin + number(node, "spacing", 0), flag(node, "vertical", false));
                        }
                    }
                    case "gauge", "energygauge", "fluidtank", "fluidslot", "button" ->
                        row(rows, tag, name, style, node.getAttribute("event"), x, y,
                                number(node, "width", 0), number(node, "height", 0));
                }
            }
        }
    }
}
