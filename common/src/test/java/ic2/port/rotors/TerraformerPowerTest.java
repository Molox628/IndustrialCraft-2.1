package ic2.port.rotors;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class TerraformerPowerTest {
    @Test void fractionalBlueprintDoesNotGetFreeFailedOperations() {
        var p=new TerraformerPower();
        p.add(100000);
        long price=TerraformerPower.price(1.25);
        for (int i=0;i<8;i++) p.use(price,false);
        assertEquals(99999,p.whole());
        assertEquals(0,p.credit());
        p.use(price,true);
        assertEquals(99997,p.whole());
        assertEquals(7500000,p.credit());
        var loaded=new TerraformerPower();
        loaded.restore(p.whole(),p.credit());
        for (int i=0;i<3;i++) loaded.use(price,true);
        assertEquals(99994,loaded.whole());
        assertEquals(0,loaded.credit());
        assertEquals(6,loaded.demand());
    }

    @Test void invalidThirdPartyInputsNeverIncreaseTheEnergyBalance() {
        var p=new TerraformerPower();
        for (double cost:new double[]{Double.NaN,Double.NEGATIVE_INFINITY,Double.POSITIVE_INFINITY,-1,100001}) {
            long price=TerraformerPower.price(cost);
            assertFalse(p.ready(price));
            assertThrows(IllegalArgumentException.class,()->p.use(price,true));
        }
        assertFalse(p.ready(TerraformerPower.price(5)));
        assertTrue(p.ready(TerraformerPower.price(0)));
        assertTrue(TerraformerPower.price(Double.MIN_VALUE)>0);
        assertThrows(IllegalArgumentException.class,()->p.add(-1));
        assertThrows(IllegalArgumentException.class,()->p.add(100001));
        assertEquals(0,p.whole());
        p.restore(0,-1);
        assertEquals(0,p.credit());
    }
}
