package ic2.port.equipment;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static ic2.port.equipment.Gear.*;

final class EquipmentReadoutTest {
    @Test void poweredArmorHasPerPieceThresholdsIndependentOfHudMode() {
        var pieces = new Gear[]{NANO_HELMET,NANO_CHESTPLATE,NANO_LEGGINGS,NANO_BOOTS,
                QUANTUM_HELMET,QUANTUM_CHESTPLATE,QUANTUM_LEGGINGS,QUANTUM_BOOTS};
        int[] expected = {3,7,5,3,3,10,6,3};
        for (int i=0; i<pieces.length; i++) {
            var piece=pieces[i];
            int threshold=i<4 ? 5000 : 20000;
            assertEquals(0,piece.displayedArmor(threshold-1),piece.id());
            assertEquals(expected[i],piece.displayedArmor(threshold),piece.id());
            assertEquals(expected[i],piece.displayedArmor(piece.capacity()),piece.id());
        }
        for (var gear : Gear.values())
            if (!gear.suit()) assertEquals(0,gear.displayedArmor(Integer.MAX_VALUE),gear.id());
    }

    @Test void displayedChargeUsesThreeSignificantDigitsAndKeepsTinyValues() {
        assertEquals("0 /30 k EU",HudReadout.charge(0,30000));
        assertEquals("987 /10 M EU",HudReadout.charge(987,10_000_000));
        assertEquals("1.23 k/1 M EU",HudReadout.charge(1234,1_000_000));
        assertEquals("1.24 k/300 k EU",HudReadout.charge(1235,300_000));
        assertEquals("150 k/300 k EU",HudReadout.charge(150_000,300_000));
        assertEquals("2.15 G/2.15 G EU",HudReadout.charge(Integer.MAX_VALUE,Integer.MAX_VALUE));
    }

    @Test void tankAndChargePercentagesAreBoundedAndNeverOverflow() {
        assertEquals(0,HudReadout.percent(-1,80000));
        assertEquals(0,HudReadout.percent(0,30000));
        assertEquals(50,HudReadout.percent(40000,80000));
        assertEquals(99,HudReadout.percent(29999,30000));
        assertEquals(100,HudReadout.percent(80000,80000));
        assertEquals(100,HudReadout.percent(Integer.MAX_VALUE,100));
        assertEquals(100,HudReadout.percent(Integer.MAX_VALUE,Integer.MAX_VALUE));
        assertEquals(-1,HudReadout.percent(10,0));
    }
}
