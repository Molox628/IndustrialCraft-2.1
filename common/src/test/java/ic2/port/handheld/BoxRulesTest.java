package ic2.port.handheld;

import ic2.port.catalog.CreativeCatalog;
import ic2.port.energy.Cable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static ic2.port.handheld.BoxRules.*;
import static org.junit.jupiter.api.Assertions.*;

class BoxRulesTest {
    @Test void originalRowsAndBoundingSlots() {
        assertEquals(9, TOOLS.size);
        assertEquals(8, TOOLS.x(0));
        assertEquals(152, TOOLS.x(8));
        assertEquals(41, TOOLS.y(8));
        assertEquals(12, CONTAINMENT.size);
        assertEquals(53, CONTAINMENT.x(0));
        assertEquals(107, CONTAINMENT.x(11));
        assertEquals(55, CONTAINMENT.y(11));
    }
    @Test void everyBoxSlotMatchesThe628OriginalStacks() throws IOException {
        // The reference travels in tools/legacy in both the checkout and the stand-alone source ZIP.
        Path root = Files.isDirectory(Path.of("tools/legacy")) ? Path.of(".") : Path.of("..");
        var rows = Files.readAllLines(root.resolve("tools/legacy/held-rules.tsv"));
        assertEquals(628, CreativeCatalog.STACKS.size());
        var checked = new HashSet<String>();
        for (var line : rows) {
            var row = line.split("\t", -1);
            BoxRules box = switch (row[0]) {
                case "held_tool_box" -> TOOLS;
                case "held_containment_box" -> CONTAINMENT;
                default -> null;
            };
            if (box == null) continue;
            int slot = Integer.parseInt(row[1]);
            assertTrue(slot >= 0 && slot < box.size && checked.add(row[0] + "/" + slot));
            assertEquals(Integer.parseInt(row[2]), box.x(slot));
            assertEquals(Integer.parseInt(row[3]), box.y(slot));
            assertTrue(row[9].isEmpty(), "Reference threw on " + line);
            var accepted = Set.of(row[8].split(","));
            for (int i = 0; i < CreativeCatalog.STACKS.size(); i++) {
                var sample = CreativeCatalog.STACKS.get(i);
                assertEquals(accepted.contains(Integer.toString(i)), box.accepts(sample.id(), 0),
                        box + " slot " + slot + " item " + i + " " + sample);
            }
        }
        assertEquals(TOOLS.size + CONTAINMENT.size, checked.size());
    }

    @Test void toolBoxUsesTheIBoxableContractAndChargingMode() {
        for (var wire : Cable.TYPES.keySet()) assertTrue(TOOLS.accepts("ic2:" + wire, 0));
        for (var tool : new String[]{"meter", "electric_hoe", "scanner", "crop_stick", "dynamite",
                "painter_light_blue", "bronze_pipe_medium", "drill", "mining_laser", "forge_hammer"})
            assertTrue(TOOLS.accepts("ic2:" + tool, 0));
        assertFalse(TOOLS.accepts("ic2:charging_re_battery", 0));
        assertTrue(TOOLS.accepts("ic2:charging_re_battery", 1));
        assertFalse(TOOLS.accepts("ic2:charging_re_battery", 2));
        assertFalse(TOOLS.accepts("minecraft:diamond_pickaxe", 0));
        assertFalse(TOOLS.accepts("ic2:advanced_re_battery", 0));
        assertFalse(TOOLS.accepts("ic2:tool_box", 0));
        assertFalse(TOOLS.accepts("ic2:quantum_helmet", 0));
    }
    @Test void reactorPartsAreNotInterchangeableWithRadioactiveMaterials() {
        for (var name : new String[]{"quad_mox_fuel_rod", "uranium_fuel_rod", "depleted_dual_uranium",
                "rtg_pellet", "tiny_plutonium", "legacy_mox_pellet"})
            assertTrue(CONTAINMENT.accepts("ic2:" + name, 0));
        for (var name : new String[]{"lithium_fuel_rod", "fuel_rod", "uranium_ore", "containment_box", "heat_vent"})
            assertFalse(CONTAINMENT.accepts("ic2:" + name, 0));
    }
}
