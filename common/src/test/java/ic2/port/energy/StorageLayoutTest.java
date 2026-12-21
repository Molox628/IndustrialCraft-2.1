package ic2.port.energy;

import ic2.api.energy.Side;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static ic2.port.energy.StorageLayout.*;

class StorageLayoutTest {
    @Test void originalContainersNeverOwnWornArmorOrExposeDispenserSlots() {
        assertEquals(11, values().length);
        for (var screen : values()) {
            boolean pad = screen.name().startsWith("CHARGEPAD_");
            boolean transformer = screen.name().endsWith("_TRANSFORMER");
            assertEquals(transformer ? 219 : pad ? 161 : 196, screen.height);
            assertEquals(transformer ? 36 : pad ? 38 : 42, screen.slots());
            var ownership = new HashSet<String>();
            for (int i = 0; i < screen.slots(); i++) {
                var c = screen.cell(i);
                assertTrue(ownership.add(c.owner() + "/" + c.index()), "duplicate inventory alias");
                if (i < 36) {
                    assertEquals(Owner.PLAYER, c.owner());
                    assertEquals(i < 27 ? i + 9 : i - 27, c.index());
                    assertEquals(8 + 18 * (i % 9), c.x());
                    assertEquals(screen.height - (i >= 27 ? 24 : 82 - 18 * (i / 9)), c.y());
                } else if (!pad && i < 40) {
                    assertEquals(new Cell(Owner.ARMOR, i, 8 + 18 * (i - 36), 84), c);
                } else {
                    int slot = i - (pad ? 36 : 40);
                    assertEquals(new Cell(Owner.UNIT, slot, 56, slot == 0 ? 17 : 53), c);
                }
            }
            assertThrows(IndexOutOfBoundsException.class, () -> screen.cell(-1));
            assertThrows(IndexOutOfBoundsException.class, () -> screen.cell(screen.slots()));
        }
    }

    @Test void completeIntRangeThroughSignedMenuProperties() {
        for (int eu : new int[]{0, 32767, 32768, 65535, 65536, 300000, 4000000, 39999999, 40000000})
            assertEquals(eu, join((short)eu, (short)(eu >>> 16)));
    }

    @Test void requestsAreBoundToTheOpenScreen() {
        for (var screen : values()) {
            for (int button : new int[]{Integer.MIN_VALUE, -1, 3, 7, 100, Integer.MAX_VALUE})
                assertEquals(-1, screen.requestedMode(0, button));
            if (screen.transformer) {
                for (int button = 0; button < 3; button++) assertEquals(button, screen.requestedMode(1, button));
            } else {
                int count = screen.pad ? 2 : 7;
                for (int i = 0; i < count; i++) assertEquals((i+1)%count, screen.requestedMode(i, 0));
                assertEquals(-1, screen.requestedMode(0, 1));
                assertEquals(-1, screen.requestedMode(0, 2));
            }
        }
    }

    @Test void padChargeRatesAndOneForbiddenFace() {
        int tier = 0;
        for (var screen : List.of(CHARGEPAD_BATBOX, CHARGEPAD_CESU, CHARGEPAD_MFE, CHARGEPAD_MFSU)) {
            assertEquals(++tier, screen.tier);
            assertEquals(new int[]{0, 40000, 300000, 4000000, 40000000}[tier], screen.capacity);
            assertEquals(new int[]{0, 64, 256, 1024, 4096}[tier], padOffer(tier, 10000));
            assertEquals(13, padOffer(tier, 13));
            assertEquals(0, padOffer(tier, 0));
        }
        for (var front : Side.values()) if (front != Side.UP) {
            int inputs = 0;
            for (var side : Side.values()) if (padAccepts(front, side)) inputs++;
            assertEquals(4, inputs);
            assertFalse(padAccepts(front, Side.UP));
            assertFalse(padAccepts(front, front));
        }
        assertTrue(padSignal(0, true));
        assertFalse(padSignal(0, false));
        assertFalse(padSignal(1, true));
        assertTrue(padSignal(1, false));
    }

    @Test void preferredSideIsASelectionRuleForOverlappingInputs() {
        for (var side : Side.values()) {
            int preferred = preferredSocket(side);
            for (int slot = -1; slot < 9; slot++) {
                boolean valid = slot == 0 || slot == 1;
                boolean priority = side == Side.UP ? slot == 0 : side != Side.DOWN || slot == 1;
                assertEquals(valid && priority, socketReachable(slot, preferred, true));
                assertEquals(valid, socketReachable(slot, preferred, false));
            }
        }
    }

    @Test void everyTransformerPreservesStoredEUThroughAllSixRotationsAndModeChanges() {
        for (var kind : PowerUnit.Kind.values()) if (kind.transformer) {
            var unit = new PowerUnit(kind);
            for (var front : Side.values()) for (int button = 0; button < 3; button++) {
                for (boolean signal : List.of(true, false)) {
                    int mode = StorageLayout.valueOf(kind.name()).requestedMode(unit.mode(), button);
                    unit.restore(kind.capacity, mode);
                    unit.configure(front, signal);
                    boolean up = button == 2 || button == 0 && signal;
                    assertEquals(kind.capacity, unit.energy());
                    assertEquals(up ? 1 : 4, unit.sourcePackets());
                    assertEquals(kind.capacity / 2, unit.availableEu());
                    for (var side : Side.values()) {
                        assertEquals((side == front) == up, unit.emitsTo(side));
                        assertEquals((side == front) != up, unit.acceptsFrom(side));
                    }
                }
            }
        }
    }
}
