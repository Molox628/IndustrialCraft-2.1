package ic2.port.materials;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FoamSupplyTest {
    @Test void onlyIndividuallyCompleteShotsCountButPackDrainsFirst() {
        assertEquals(0,new FoamSupply(99,99).limit(false));
        var supply = new FoamSupply(799,349);
        assertEquals(10,supply.limit(false));
        assertEquals(1,supply.limit(true));
        assertEquals(new FoamSupply(799,249),supply.after(1));
        assertEquals(new FoamSupply(148,0),supply.after(10));
        assertThrows(IllegalArgumentException.class, () -> supply.after(11));
    }

    @Test void invalidTanksNeverProvideFoam() {
        for (var bad : new FoamSupply[]{new FoamSupply(-1,0),new FoamSupply(1,80001),
                new FoamSupply(8001,80000),new FoamSupply(8000,Integer.MIN_VALUE)}) {
            assertEquals(0,bad.limit(false));
            assertThrows(IllegalArgumentException.class,() -> bad.after(1));
        }
    }

    @Test void exactBalanceEvenForBlockedBlocksAndRemainders() {
        for (int tool=0;tool<=8000;tool+=73) for (int pack=0;pack<=80000;pack+=431) {
            var supply = new FoamSupply(tool,pack);
            assertTrue(supply.limit(false)<=10);
            for (int n=0;n<=supply.limit(false);n++) {
                var left=supply.after(n);
                assertTrue(left.valid());
                assertEquals(tool+pack-100*n,left.tool()+left.pack());
                assertTrue(left.pack()==0 || left.tool()==tool);
            }
        }
    }
}
