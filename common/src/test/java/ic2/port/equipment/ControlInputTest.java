package ic2.port.equipment;

import org.junit.jupiter.api.Test;

import static ic2.port.equipment.ControlInput.*;
import static ic2.port.equipment.JetpackFlight.Pack.*;
import static org.junit.jupiter.api.Assertions.*;

class ControlInputTest {
    @Test void allSevenBitCombinationsRoundTripInLegacyKeyOrder() {
        assertEquals(1, pack(true, false, false, false, false, false, false));
        assertEquals(9, pack(true, false, false, true, false, false, false));
        assertEquals(65, pack(true, false, false, false, false, false, true));
        assertEquals(24, pack(false, false, false, true, true, false, false));
        for (int bits = 0; bits < 128; bits++) {
            assertTrue(valid(bits));
            assertEquals(bits, pack(ALT.down(bits), BOOST.down(bits), FORWARD.down(bits), MODE.down(bits),
                    JUMP.down(bits), SIDE_INVENTORY.down(bits), HUD.down(bits)));
        }
        assertFalse(valid(-1));
        assertFalse(valid(-128));
        assertFalse(valid(128));
        assertFalse(valid(256));
    }

    @Test void helmetAndHoverTimersAreIndependentOfPacketRateAndOtherPlayers() {
        var user = new State();
        var other = new State();
        user.keys = 65;
        assertFalse(user.helmet(false)); // Goggles have no HUD.
        assertTrue(user.helmet(true));
        assertFalse(other.helmet(true));
        assertFalse(user.flight());
        int helmet = 0, jetpack = 0;
        for (int tick = 0; tick <= 21; tick++) {
            for (int packet = 0; packet < 5; packet++) {
                user.keys = 0;
                assertFalse(user.helmet(true));
                user.keys = tick == 0 ? 65 : 25; // Alt, M and jump.
            }
            var head = Toggle.tick(helmet, user.helmet(true));
            var chest = Toggle.tick(jetpack, user.flight());
            assertEquals(tick % 10 == 0, head.changed());
            assertEquals(tick % 10 == 1, chest.changed());
            helmet = head.remaining();
            jetpack = chest.remaining();
        }
        other.keys = 9;
        assertTrue(other.helmet(false));
    }

    @Test void firstHelmetKeepsItsTimerWhileASecondHelmetIsWorn() {
        var first = Toggle.tick(0, true);
        var second = Toggle.tick(0, true);
        assertTrue(first.changed() && second.changed());
        for (int tick = 1; tick <= 20; tick++) second = Toggle.tick(second.remaining(), true);
        assertTrue(second.changed());
        assertEquals(9, first.remaining());
        for (int tick = 1; tick < 10; tick++) {
            first = Toggle.tick(first.remaining(), false);
            assertFalse(first.changed());
        }
        assertTrue(Toggle.tick(first.remaining(), true).changed());
        assertEquals(new Toggle(false, 9), Toggle.tick(Integer.MAX_VALUE, true));
    }

    @Test void quantumBoostCountsOnlyActiveLeggingTicksAndResetsJumpOnRemoval() {
        int first = 0, second = 0;
        for (int tick = 0; tick < 9; tick++) first = nextSpeedTicker(first);
        assertEquals(9, first);
        assertEquals(1, nextSpeedTicker(second));
        assertEquals(0, nextSpeedTicker(first));
        var user = new State();
        user.tickBoots(2);
        user.jumpCharge = .75;
        user.tickBoots(3);
        assertEquals(.75, user.jumpCharge);
        user.tickBoots(5);
        assertEquals(0, user.jumpCharge);
    }

    @Test void hudOrderWrapsAndRejectsMalformedValues() {
        var mode = Display.of(0);
        assertEquals(Display.DISABLED, mode);
        assertEquals(Display.BASIC, mode.next());
        assertEquals(Display.EXTENDED, mode.next().next());
        assertEquals(Display.ADVANCED, mode.next().next().next());
        assertEquals(Display.DISABLED, Display.ADVANCED.next());
        assertEquals(Display.DISABLED, Display.of(-1));
        assertEquals(Display.DISABLED, Display.of(Integer.MAX_VALUE));
    }

    @Test void jetpacksShareControlsButKeepIndividualThrustLimitsAndCosts() {
        var organic = JetpackFlight.step(BIOGAS, 30000, 30000, false, false, true, false, 0, 80, 256);
        assertEquals(2, organic.cost());
        assertEquals(.2, organic.velocityY(), 1e-6);
        var low = JetpackFlight.step(BIOGAS, 3000, 30000, false, false, true, false, 0, 80, 256);
        assertEquals(.1, low.velocityY(), 1e-6);
        var hover = JetpackFlight.step(BIOGAS, 30000, 30000, false, true, false, true, -.25, 80, 256);
        assertEquals(1, hover.cost());
        assertEquals(-.2, hover.velocityY(), 1e-6);
        var quantum = JetpackFlight.step(QUANTUM, 10_000_000, 10_000_000, false, true, true, false, 0, 225, 256);
        assertEquals(7, quantum.cost());
        assertEquals(.1, quantum.velocityY(), 1e-6);
        assertEquals(.8, quantum.forward(), 1e-6);
        var electric = JetpackFlight.step(ELECTRIC, 30000, 30000, false, true, true, false, 0, 225, 256);
        assertEquals(0, electric.velocityY(), 1e-6);
        assertNull(JetpackFlight.step(BIOGAS, 0, 30000, false, true, true, false, 0, 80, 256));
    }
}
