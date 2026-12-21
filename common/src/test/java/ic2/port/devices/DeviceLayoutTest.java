package ic2.port.devices;

import ic2.port.PrivateReference;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

import static ic2.port.devices.DeviceLayout.*;
import static org.junit.jupiter.api.Assertions.*;

final class DeviceLayoutTest {
    @ic2.port.assets.RequiresImport
    @Test void allDeviceSlotsMatchForgeInOrder() throws IOException {
        Path table = PrivateReference.legacy("screens.tsv");
        var wanted=new HashSet<>(List.of(KILN,HATCH,GRATE,REACTOR_PORT,CHEST,NUKE,EXCHANGER,ELECTROLYZER,MAGNETIZER,LOADER,TRADE,ENERGY));
        for (String line : Files.readAllLines(table)) {
            var row=line.split("\t");
            String name=row[0];
            if (!wanted.remove(name)) continue;
            var layout=of(name);
            assertEquals(176,Integer.parseInt(row[2]),name);
            assertEquals(Integer.parseInt(row[3]),layout.height(),name);
            var positions=new ArrayList<String>();
            var slots=new HashSet<Integer>();
            for (var cell : layout.cells()) {
                positions.add(cell.x()+","+cell.y()+","+(cell.role()==Role.BOOTS ? "SlotArmor" : "SlotInvSlot"));
                if (cell.role()==Role.ALIAS) assertFalse(cell.acceptsInput());
                else assertTrue(slots.add(cell.slot()),name);
            }
            for (int i=0; i<36; i++) positions.add(layout.playerStart()+i,
                    (8+i%9*18)+","+(layout.height()-82+i/9*18+(i>=27 ? 4 : 0))+",Slot");
            assertEquals(Integer.parseInt(row[4]),positions.size(),name);
            assertEquals(row[5],String.join(";",positions),name);
        }
        assertTrue(wanted.isEmpty(),wanted.toString());
    }

    @Test void onlyShopOwnersCanEditTemplatesAndUpgrades() {
        assertEquals(of(TRADE).cells(),of(TRADE_ADMIN).cells());
        assertEquals(List.of(Role.TEMPLATE,Role.TEMPLATE,Role.PAYMENT,Role.OUTPUT),
                of(TRADE).cells().stream().map(Cell::role).toList());
        assertEquals(List.of(Role.TEMPLATE,Role.UPGRADE,Role.PAYMENT,Role.CHARGE),
                of(ENERGY).cells().stream().map(Cell::role).toList());
        assertEquals(List.of(new Cell(0,50,19,Role.READONLY),new Cell(1,50,38,Role.READONLY),
                new Cell(2,143,17,Role.PAYMENT),new Cell(3,143,53,Role.OUTPUT)),of(TRADE_BUY).cells());
        assertEquals(List.of(new Cell(0,50,17,Role.READONLY),new Cell(1,143,17,Role.PAYMENT),
                new Cell(2,143,53,Role.CHARGE)),of(ENERGY_BUY).cells());
        for (String name : List.of(TRADE_BUY,ENERGY_BUY))
            for (var cell : of(name).cells()) assertEquals(cell.dedicated(),cell.acceptsInput());
    }

    @ic2.port.assets.RequiresImport
    @Test void aliasCellsAlwaysReferenceOnlyOnePhysicalSlot() {
        var layout=of(NUKE);
        assertEquals(0,layout.canonical(0));
        for (int i=1; i<9; i++) assertEquals(1,layout.canonical(i));
        for (int i=9; i<45; i++) assertEquals(i,layout.canonical(i));
        assertEquals(-999,layout.canonical(-999));
        assertEquals(2,layout.cells().stream().filter(Cell::acceptsInput).count());
        assertEquals(0,layout.cells().get(1).slot());
        assertEquals(1,layout.cells().get(0).slot());
    }

    @ic2.port.assets.RequiresImport
    @Test void oldOutputSlotsCannotBeRefilledByShiftClick() {
        var before=of(LEGACY_CELLS);
        assertEquals(ELECTROLYZER,before.name());
        assertEquals(of(ELECTROLYZER).cells(),before.cells().subList(0,5));
        for (var cell : before.cells().subList(5,7)) assertFalse(cell.acceptsInput());
        assertTrue(before.upgrade("ic2:fluid_pulling_upgrade"));
        assertFalse(before.upgrade("ic2:fluid_ejector_upgrade"));
        assertFalse(before.upgrade("ic2:overclocker_upgrade"));
        assertFalse(of(KILN).cells().getFirst().acceptsInput());
        assertEquals(10,of(EXCHANGER).cells().stream().filter(c->c.role()==Role.CONDUCTOR).count());
        assertTrue(of(EXCHANGER).upgrade("ic2:advanced_ejector_upgrade"));
        assertFalse(of(EXCHANGER).upgrade("ic2:transformer_upgrade"));
        assertTrue(of(MAGNETIZER).upgrade("ic2:transformer_upgrade"));
    }
}
