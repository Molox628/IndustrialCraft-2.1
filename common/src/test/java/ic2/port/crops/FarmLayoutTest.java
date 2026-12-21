package ic2.port.crops;

import java.util.HashSet;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FarmLayoutTest {
    @Test void everyPersistedSlotIsAccessibleExactlyOnce() {
        for (var layout : FarmLayout.values()) {
            var indices = new HashSet<Integer>();
            for (var cell : layout.cells) {
                assertTrue(indices.add(cell.slot()));
                assertTrue(cell.slot() >= 0 && cell.slot() < layout.cells.size());
                assertTrue(cell.y() + 16 <= layout.height - 82);
                if (cell.slot() >= layout.battery) {
                    assertFalse(layout.automaticInput(cell.slot()));
                    assertFalse(layout.automaticOutput(cell.slot()));
                }
            }
        }
        assertEquals(16, FarmLayout.MATRON.cells.size());
        assertEquals(20, FarmLayout.HARVESTER.cells.size());
    }

    @Test void advertisedEnergyModulesDoNotReconfigureTheFarmSinkInExperimental() {
        for (var layout : FarmLayout.values()) {
            assertTrue(layout.upgrade("ic2:energy_storage_upgrade"));
            assertTrue(layout.upgrade("ic2:transformer_upgrade"));
            assertFalse(layout.upgrade("ic2:overclocker_upgrade"));
        }
        assertEquals(1, FarmLayout.TIER);
        assertEquals(10000, FarmLayout.CAPACITY);
    }

    @Test void itemAndFluidInterchangeIsDirectional() {
        var matron = FarmLayout.MATRON;
        assertTrue(matron.upgrade("ic2:fluid_pulling_upgrade"));
        assertTrue(matron.upgrade("ic2:advanced_pulling_upgrade"));
        assertFalse(matron.upgrade("ic2:ejector_upgrade"));
        assertTrue(matron.automaticInput(8));
        assertFalse(matron.automaticInput(9));
        assertTrue(matron.automaticOutput(9));
        assertFalse(matron.automaticOutput(8));
        var harvester = FarmLayout.HARVESTER;
        assertTrue(harvester.automaticInput(14));
        assertTrue(harvester.automaticOutput(14));
        assertTrue(harvester.upgrade("ic2:advanced_ejector_upgrade"));
        assertFalse(harvester.upgrade("ic2:pulling_upgrade"));
    }
}
