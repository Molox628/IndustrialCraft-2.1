package ic2.port.devices;

import java.util.HashSet;
import org.junit.jupiter.api.Test;
import static ic2.port.devices.LoaderGrid.*;
import static org.junit.jupiter.api.Assertions.*;

final class LoaderGridTest {
    @Test void mapUsesTheLegacyNibbleEventAndHasNoOverlappingCells() {
        var events=new HashSet<Integer>();
        for (int x=-4; x<=4; x++) for (int z=-4; z<=4; z++) {
            int button=event(x,z);
            assertTrue(events.add(button));
            assertEquals((x+8)+(z+8)*16,button);
            assertEquals(index(x,z),decode(button));
            for (int i=1; i<=16; i++) {
                assertEquals(button,hit(LEFT+16*(x+4)+i,TOP+16*(z+4)+i));
            }
        }
        assertEquals(81,events.size());
        assertEquals(-1,hit(LEFT,TOP+1));
        assertEquals(-1,hit(LEFT+145,TOP+1));
        assertEquals(-1,hit(LEFT+1,TOP+145));
        for (int event : new int[]{Integer.MIN_VALUE,-1,0,0x48+256,0x38,0x8d,0xff,Integer.MAX_VALUE})
            assertEquals(-1,decode(event));
    }

    @Test void centerIsPinnedAndUntrustedTicketMasksAreBounded() {
        var grid=new LoaderGrid();
        assertTrue(grid.selected(0,0));
        assertFalse(grid.toggle(event(0,0)));
        assertEquals(1,grid.size());
        grid.restore(0,new int[]{-1,-1,-1},999999999);
        assertEquals(25,grid.size());
        assertTrue(grid.selected(0,0));
        assertFalse(grid.toggle(event(4,4)));
        assertTrue(grid.toggle(event(-4,-4)));
        assertTrue(grid.toggle(event(4,4)));
        assertEquals(25,grid.size());
        var copy=new LoaderGrid();
        copy.restore(0,grid.snapshot(),0);
        assertArrayEquals(grid.snapshot(),copy.snapshot());
        var points=new HashSet<Integer>();
        copy.each((x,z)->points.add(event(x,z)));
        assertEquals(copy.size(),points.size());
        assertEquals(999999,grid.owed());
    }

    @Test void legacyRadiusMigrationAndFractionalChargeNeverCreateFreeTicks() {
        var grid=new LoaderGrid();
        for (int radius=0; radius<=2; radius++) {
            grid.restore(radius,new int[0],0);
            assertEquals((2*radius+1)*(2*radius+1),grid.size());
            assertEquals(grid.size(),grid.payment(25,1));
            assertEquals(-1,grid.payment(grid.size()-1,1));
        }
        grid.restore(0,new int[0],0);
        assertEquals(-1,grid.payment(0,.25));
        assertEquals(0,grid.payment(1,.25));
        assertEquals(250000,grid.owed());
        var copy=new LoaderGrid();
        copy.restore(0,grid.snapshot(),grid.owed());
        assertEquals(0,copy.payment(1,.5));
        assertEquals(-1,copy.payment(1,.5));
        assertEquals(1,copy.payment(1,.25));
        assertEquals(0,copy.owed());
        assertEquals(-1,copy.payment(10,Double.NaN));
        assertEquals(-1,copy.payment(10,Double.MAX_VALUE));
    }
}
