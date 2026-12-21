package ic2.port.matter;

import ic2.port.PrivateReference;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

import static ic2.port.matter.MatterLayout.*;
import static org.junit.jupiter.api.Assertions.*;

final class MatterLayoutTest {
    @Test void allSixPanelsMatchTheForgeObservation() throws IOException {
        Path table = PrivateReference.legacy("screens.tsv");
        var wanted = new HashSet<>(List.of(GENERATOR,MASS,SCANNER,STORAGE,REPLICATOR,BENCH));
        for (String line : Files.readAllLines(table)) {
            var row = line.split("\t");
            String name = row[0].equals("scanner") ? SCANNER : row[0];
            if (!wanted.remove(name)) continue;
            var layout = of(name);
            assertEquals(176,Integer.parseInt(row[2]));
            assertEquals(Integer.parseInt(row[3]),layout.height(),name);
            var positions = new ArrayList<String>();
            var slots = new HashSet<Integer>();
            for (var cell : layout.cells()) {
                boolean ghost = cell.group() == Group.GHOST;
                positions.add(cell.x()+","+cell.y()+","+(ghost ? "SlotHologramSlot" : "SlotInvSlot"));
                if (ghost) assertFalse(cell.writable());
                else {
                    assertTrue(slots.add(cell.slot()),name);
                    assertTrue(cell.slot() >= 0 && cell.slot() < (name.equals(BENCH) ? 27 : 9));
                }
            }
            for (int i=0; i<36; i++) positions.add(layout.playerStart()+i,(8+i%9*18)+","+(layout.height()-82+i/9*18+(i>=27 ? 4 : 0))+",Slot");
            assertEquals(Integer.parseInt(row[4]),positions.size(),name);
            assertEquals(row[5],String.join(";",positions),name);
            for (int i=0; i<36; i++) assertEquals(-1,layout.machineSlot(layout.playerStart()+i));
            for (int i=0; i<layout.cells().size(); i++) assertEquals(i,layout.machineSlot(layout.machineStart()+i));
            assertEquals(-1,layout.machineSlot(-999));
            assertEquals(-1,layout.machineSlot(positions.size()));
        }
        assertTrue(wanted.isEmpty(),wanted.toString());
    }

    @Test void scannerAuthorizesSaveOnlyForFinishedOrRetryableScans() {
        for (Scan state : Scan.values()) {
            boolean save = state == Scan.COMPLETED || state == Scan.TRANSFER_ERROR;
            assertEquals(save,enabled(SCANNER,1,state.ordinal(),0,0));
            assertEquals(save || state == Scan.FAILED,enabled(SCANNER,0,state.ordinal(),0,0));
            assertFalse(enabled(SCANNER,2,state.ordinal(),0,0));
        }
    }

    @Test void replicationSelectionIsLockedWhileRunningAndWrapsWithoutOverflow() {
        assertEquals(2,select(0,3,0));
        assertEquals(0,select(2,3,1));
        assertEquals(0,select(0,0,1));
        for (int mode=0; mode<=2; mode++) {
            assertEquals(mode==0,enabled(REPLICATOR,0,0,mode,2));
            assertEquals(mode==0,enabled(REPLICATOR,1,0,mode,2));
            assertEquals(mode!=0,enabled(REPLICATOR,3,0,mode,2));
            assertFalse(enabled(REPLICATOR,2,0,mode,2));
            assertFalse(enabled(REPLICATOR,4,0,mode,0));
            assertTrue(enabled(REPLICATOR,5,0,mode,2));
        }
        assertTrue(enabled(STORAGE,3,0,0,0));
        assertFalse(enabled(STORAGE,2,0,0,0));
    }

    @Test void upgradeFamiliesAndLegacyBatteryWithdrawal() {
        assertTrue(upgrades(STORAGE).isEmpty());
        assertTrue(upgrades(SCANNER).isEmpty());
        assertTrue(upgrades(REPLICATOR).contains("fluid_pulling_upgrade"));
        assertTrue(upgrades(GENERATOR).contains("fluid_ejector_upgrade"));
        assertFalse(upgrades(BENCH).contains("overclocker_upgrade"));
        assertEquals(7,of(GENERATOR).cells().size());
        var old = of(RECOVERY).cells().stream().filter(c -> c.slot()==3).findFirst().orElseThrow();
        assertFalse(old.writable());
    }
}
