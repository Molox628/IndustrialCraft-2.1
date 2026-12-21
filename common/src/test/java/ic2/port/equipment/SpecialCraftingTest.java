package ic2.port.equipment;

import ic2.port.energy.Battery;
import org.junit.jupiter.api.Test;

import static ic2.port.equipment.SpecialCrafting.Repair.*;
import static org.junit.jupiter.api.Assertions.*;

class SpecialCraftingTest {
    @Test void condensatorRepairIsPerOccupiedSlot() {
        assertEquals(9_999, RSH.remainingDamage(19_999, 1));
        assertEquals(94_999, LZH_REDSTONE.remainingDamage(99_999, 1));
        assertEquals(59_999, LZH_LAPIS.remainingDamage(99_999, 1));
        assertEquals(19_999, LZH_LAPIS.remainingDamage(99_999, 2));
        assertEquals(0, RSH.remainingDamage(19_999, 2));
        assertEquals(0, LZH_LAPIS.remainingDamage(99_999, 8));
        assertEquals(60_000, LZH_REDSTONE.remainingDamage(100_000, 8));
    }

    @Test void legacyDyeColorsAndBrightnessAreStable() {
        var mix = new SpecialCrafting.Colors();
        assertTrue(mix.empty());
        mix.add(SpecialCrafting.dye(14));
        assertEquals(11_546_150, mix.result());
        mix.add(SpecialCrafting.dye(11));
        assertEquals(11_359_128, mix.result());
        var reversed = new SpecialCrafting.Colors();
        reversed.add(SpecialCrafting.dye(11));
        reversed.add(11_546_150);
        assertEquals(mix.result(), reversed.result());
        for (int i = 0; i < 16; i++) {
            var repeated = new SpecialCrafting.Colors();
            for (int n = 0; n < 8; n++) repeated.add(SpecialCrafting.dye(i));
            assertEquals(SpecialCrafting.dye(i), repeated.result());
        }
    }

    @Test void electricPackCanReceiveButCannotSupplyExternalPower() {
        var cell = Gear.JETPACK_ELECTRIC;
        assertEquals(30_000, cell.capacity());
        assertEquals(60, Battery.transfer(cell, 1, 0, 180, false));
        assertEquals(1, Battery.transfer(cell, 1, 29_999, 60, false));
        assertEquals(0, Battery.transfer(cell, 0, 0, 180, false));
        assertEquals(0, Battery.transfer(cell, 1, 100, 100, true));
    }

    @Test void electricPackCostsAndThrustFollowChargeAndAltitude() {
        assertNull(flight(0, true, 0, 80));
        assertNull(flight(30000, false, 0, 80));
        var full = flight(30000, true, 0, 80);
        assertEquals(.14, full.velocityY(), 1e-6);
        assertEquals(.084, full.forward(), 1e-6);
        assertEquals(8, full.cost());
        assertEquals(.07, flight(750, true, 0, 80).velocityY(), 1e-6);
        assertEquals(3, flight(3, true, 0, 80).cost());
        assertEquals(.6, flight(30000, true, .55, 80).velocityY(), 1e-6);
        assertEquals(.07, flight(30000, true, 0, 187.5).velocityY(), 1e-6);
        assertEquals(0, flight(30000, true, 0, 200).velocityY());
        assertEquals(0, JetpackFlight.step(30000, true, false, true, false, 0, 80, 256).cost());
    }

    private static JetpackFlight flight(int charge, boolean jump, double speed, double y) {
        return JetpackFlight.step(charge, false, false, jump, false, speed, y, 256);
    }

    @Test void hoverLimitsVerticalAccelerationAndRespectsExistingMomentum() {
        var idle = hover(false, false, -.05);
        assertEquals(0, idle.velocityY());
        assertEquals(.56, idle.forward(), 1e-6);
        assertEquals(7, idle.cost());
        assertEquals(.1, hover(true, false, 0).velocityY(), 1e-6);
        assertEquals(-.1, hover(false, true, -.2).velocityY(), 1e-6);
        assertEquals(.22, hover(false, false, .22).velocityY(), 1e-6);
        assertEquals(-.36, hover(false, false, -.5).velocityY(), 1e-6);
    }

    private static JetpackFlight hover(boolean jump, boolean sneak, double speed) {
        return JetpackFlight.step(30000, false, true, jump, sneak, speed, 80, 256);
    }
}
