package ic2.port.devices;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static ic2.port.devices.DeviceLayout.*;

@ic2.port.assets.RequiresImport
class ReactorPortLayoutTest {
    @Test void originalXmlHasOnePhysicalUpgradeBeforeThePlayerInventory() {
        assertTrue(supports(REACTOR_PORT));
        var view = of(REACTOR_PORT);
        assertEquals(176,view.guide().width());
        assertEquals(166,view.height());
        assertEquals(0,view.machineStart());
        assertEquals(1,view.playerStart());
        assertEquals(8,view.guide().inventoryX());
        assertEquals(84,view.guide().inventoryY());
        assertEquals(List.of(new Cell(0,80,43,Role.UPGRADE)),view.cells());
        assertTrue(view.upgrade("ic2:fluid_ejector_upgrade"));
        assertTrue(view.upgrade("ic2:fluid_pulling_upgrade"));
        assertFalse(view.upgrade("ic2:ejector_upgrade"));
        assertFalse(view.upgrade("ic2:pulling_upgrade"));
        assertFalse(view.upgrade("ic2:overclocker_upgrade"));
        assertEquals(2,view.upgrades().size());
    }
}
