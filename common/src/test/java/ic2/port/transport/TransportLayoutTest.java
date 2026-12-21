package ic2.port.transport;

import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import static ic2.port.transport.TransportLayout.*;
import static org.junit.jupiter.api.Assertions.*;

class TransportLayoutTest {
    private static void verify(String name, boolean extra, int w, int h, int machineSlots) {
        var layout = TransportLayout.of(name,extra);
        assertEquals(w,layout.width(),name);
        assertEquals(h,layout.height(),name);
        assertEquals(machineSlots+36,layout.cells().size(),name);
        var player = new HashSet<Integer>();
        var machine = new HashSet<Integer>();
        var used = new HashSet<Integer>();
        for (var slot : layout.cells()) {
            assertTrue(slot.x() > 0 && slot.x()+16 < w && slot.y() > 0 && slot.y()+16 < h,name);
            assertTrue(used.add(slot.x()+w*slot.y()),name);
            if (slot.role() == Role.PLAYER) assertTrue(player.add(slot.index()),name);
            else assertTrue(machine.add(slot.index()),name);
        }
        for (int i = 0; i < 36; i++) assertTrue(player.contains(i),name);
        assertEquals(machineSlots,machine.size(),name);
    }

    @Test void originalDimensionsAndOwnership() {
        verify("wooden_storage_box",false,176,166,27);
        verify("bronze_storage_box",false,176,202,45);
        verify("iron_storage_box",false,176,202,45);
        verify("steel_storage_box",false,176,238,63);
        verify("iridium_storage_box",false,338,238,126);
        verify("item_buffer",false,176,232,50);
        verify("item_buffer_2",false,176,166,13);
        verify("item_buffer_2",true,176,202,45);
        verify("tank",false,176,166,4);
        for (String metal : List.of("bronze","iron","steel","iridium")) {
            verify(metal+"_tank",false,176,166,0);
            verify(metal+"_tank",true,176,166,4);
        }
        assertThrows(IllegalArgumentException.class, () -> TransportLayout.of("item_buffer",true));
        assertThrows(IllegalArgumentException.class, () -> TransportLayout.of("teleporter",false));
    }

    @Test void recoveryIsDisjointAndWithdrawOnly() {
        var small = TransportLayout.of("item_buffer_2",false);
        var extra = TransportLayout.of("item_buffer_2",true);
        boolean[] allocated = new boolean[SMALL_SAVED];
        for (var layout : List.of(small,extra)) for (var slot : layout.cells()) {
            if (slot.role() == Role.PLAYER) continue;
            assertFalse(allocated[slot.index()]);
            allocated[slot.index()] = true;
            assertEquals(slot.index() >= SMALL_ACTIVE,slot.output());
            assertEquals(slot.index() >= SMALL_STOCK && slot.index() < SMALL_ACTIVE,slot.module());
        }
        for (boolean used : allocated) assertTrue(used);
    }

    @Test void everyOldSlotIncludingHiddenPaddingSurvivesExactlyOnce() {
        for (int config = 0; config < 4; config++) {
            var selected = new HashSet<Integer>();
            for (int i = 0; i < 54; i++) {
                boolean module = i == 48 && (config & 1) != 0 || i == 49 && (config & 2) != 0;
                var index = migratedIndex("item_buffer_2",i,module);
                assertTrue(selected.add(index));
                if (i < 9) assertEquals(i,index);
                else if (module) assertEquals(i-48+9,index);
                else assertTrue(index >= SMALL_ACTIVE && index < SMALL_SAVED);
            }
            selected.clear();
            for (int i = 0; i < 27; i++) {
                var index = migratedIndex("item_buffer",i,config > 0);
                assertTrue(selected.add(index));
                assertEquals(i == 24 && config > 0 ? 48 : i,index);
            }
        }
    }

    @Test void twoBankGeometryAndAccessMatchOriginalInventoryOrder() {
        var large = TransportLayout.of("item_buffer",false);
        assertEquals(new Cell(Role.PLAYER,9,8,150), large.cells().getFirst());
        assertEquals(new Cell(Role.STOCK,24,8,18), large.cells().get(36));
        assertEquals(new Cell(Role.STOCK,0,98,18), large.cells().get(60));
        assertEquals(new Cell(Role.ITEM_MODULE,49,125,128), large.cells().getLast());
        for (var slot : large.cells()) if (slot.role() == Role.STOCK) {
            assertEquals(slot.x() > 88,preferred(slot.index(),true));
            assertEquals(slot.x() < 88,preferred(slot.index(),false));
        }
        assertFalse(preferred(48,true));
        assertFalse(preferred(49,false));
    }
}
