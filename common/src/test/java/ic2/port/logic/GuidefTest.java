package ic2.port.logic;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

@ic2.port.assets.RequiresImport
class GuidefTest {
    @Test void layoutsResolveToTheBackingInventoryWithoutChangingSaveIndices() {
        assertEquals(15, Machine.ids().size());
        for (String id : Machine.ids()) {
            var layout = MachineLayout.of(id);
            assertSame(layout, MachineLayout.of(id));
            var outputs = layout.cells().stream().filter(MachineLayout.Cell::output)
                    .map(MachineLayout.Cell::slot).collect(Collectors.toSet());
            assertEquals(java.util.Arrays.stream(new Machine(id).outputSlots()).boxed().collect(Collectors.toSet()),
                    outputs, id);
            assertEquals(layout.cells().size()-outputs.size(),layout.machineTargets().size(),id);
            assertEquals(layout.inventoryY(),layout.height()-82,id);
            assertEquals(8,layout.inventoryX(),id);
            assertEquals(id.equals("batbox") ? 4 : 0, layout.armorSlots(), id);
            for (int index : layout.machineTargets()) assertFalse(layout.cells().get(index).output(),id);
            for (var slot : layout.cells()) {
                if (slot.group().equals("coil")) assertEquals(1,slot.limit());
                // 1.12.2 SlotInvSlot exposes the normal inventory limit for the blade socket.
                if (slot.group().equals("cutterInputSlot")) assertEquals(64,slot.limit());
            }
        }
    }

    private static MachineLayout.Cell cell(String id, int slot) {
        return MachineLayout.of(id).cells().stream().filter(c -> c.slot()==slot).findFirst().orElseThrow();
    }

    @Test void namedSlotsAndGridDimensionsFollowLegacyGuidef() {
        assertEquals(new MachineLayout.Cell(1,116,35,"output","large"),cell("macerator",1));
        assertEquals(new MachineLayout.Cell(2,70,34,"cutterInputSlot","plain"),cell("block_cutter",2));
        assertEquals(124,cell("centrifuge",5).x());
        assertEquals(54,cell("centrifuge",5).y());
        assertEquals(122,cell("ore_washing_plant",5).x());
        assertEquals(62,cell("ore_washing_plant",5).y());
        assertFalse(MachineLayout.of("ore_washing_plant").inventoryTitle());
        assertEquals(43,cell("blast_furnace",4).y());
        assertEquals(62,cell("macerator",10).y());
        assertEquals(84,MachineLayout.of("generator").inventoryY());
        assertEquals(62,cell("electric_heat_generator",3).y());
        assertEquals(45,cell("electric_heat_generator",10).y());
        assertEquals(114,MachineLayout.of("batbox").inventoryY());
        assertEquals(80,cell("canner",3).y());
    }

    @Test void everyOutputIsExcludedFromShiftClickEvenWhenPartlyFilled() {
        for (String id : Machine.ids()) {
            var layout = MachineLayout.of(id);
            var order = layout.machineTargets().stream().map(layout.cells()::get).toList();
            assertEquals(order.size(),Set.copyOf(order).size());
            assertTrue(order.stream().noneMatch(MachineLayout.Cell::output));
            if (id.equals("recycler"))
                assertEquals(List.of(3,7,8,9,10,0),order.stream().map(MachineLayout.Cell::slot).toList());
            if (id.equals("batbox"))
                assertEquals(List.of("charge","discharge"),order.stream().map(MachineLayout.Cell::group).toList());
        }
    }

    @Test void guidefKeepsGaugeAndRecipeClickCoordinates() {
        assertTrue(MachineLayout.of("macerator").widgets().contains(
                new Guidef.Widget("button","","",80,38,21,11,"macerator")));
        assertTrue(MachineLayout.of("generator").widgets().contains(
                new Guidef.Widget("energygauge","","bar",100,39,0,0,"")));
        assertTrue(MachineLayout.of("blast_furnace").widgets().contains(
                new Guidef.Widget("fluidslot","fluid","",55,42,0,0,"")));
        assertEquals(2,MachineLayout.of("block_cutter").widgets().stream()
                .filter(w->w.type().equals("button")).count());
    }

    @Test void missingSlotBindingFailsBeforeMenuOpens() {
        assertThrows(IllegalStateException.class, ()-> Guidef.load("macerator",Map.of()));
        assertThrows(IllegalArgumentException.class, ()-> Guidef.load("../generator",Map.of()));
    }
}
