package ic2.port.mining;

import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

import static ic2.port.mining.Mining.Machine.*;
import static org.junit.jupiter.api.Assertions.*;

final class MiningLayoutTest {
    @Test void noAliasedSlotsAndOnlyAccessibleGroups() {
        for (var kind : Mining.Machine.values()) {
            var layout = MiningLayout.of(kind);
            assertEquals(kind != PUMP, layout.playerFirst());
            assertEquals(kind == ADVANCED_MINER ? 121 : 84, layout.inventoryY());
            assertEquals(switch (kind) { case MINER -> 20; case PUMP -> 7; case ADVANCED_MINER -> 21; },
                    layout.cells().size());
            var slots = new HashSet<Integer>();
            for (var cell : layout.cells()) {
                assertTrue(slots.add(cell.slot()));
                assertTrue(cell.slot() >= 0 && cell.slot() < kind.rows * 9);
                assertTrue(cell.x() >= 0 && cell.x() + 16 <= 176 && cell.y() + 16 <= layout.inventoryY());
                assertTrue(cell.slot() < 24);
            }
        }
        var pump = MiningLayout.of(PUMP);
        assertEquals(List.of(0, 1, 3, 4, 5, 6, 7), pump.cells().stream().map(MiningLayout.Cell::slot).toList());
        assertEquals(new MiningLayout.Cell(2, 8, 58, "scanner"), MiningLayout.of(MINER).cells().get(1));
    }

    @Test void runningMinerAllowsResetButLocksFilters() {
        var layout = MiningLayout.of(ADVANCED_MINER);
        for (int event : new int[]{Integer.MIN_VALUE, -1, 0, 1, 2, 3, Integer.MAX_VALUE}) {
            assertEquals(event == 0, layout.canPress(event, true));
            assertEquals(event >= 0 && event <= 2, layout.canPress(event, false));
            assertFalse(MiningLayout.of(MINER).canPress(event, false));
            assertFalse(MiningLayout.of(PUMP).canPress(event, false));
        }
    }

    @Test void upgradeFamiliesFollowTheOriginalProperties() {
        for (var kind : Mining.Machine.values()) {
            var layout = MiningLayout.of(kind);
            assertEquals(kind == ADVANCED_MINER, layout.acceptsUpgrade("ic2:redstone_inverter_upgrade"));
            assertEquals(kind != ADVANCED_MINER, layout.acceptsUpgrade("ic2:advanced_ejector_upgrade"));
            assertEquals(kind != MINER, layout.acceptsUpgrade("ic2:overclocker_upgrade"));
            assertEquals(kind == PUMP, layout.acceptsUpgrade("ic2:energy_storage_upgrade"));
            assertEquals(kind == PUMP, layout.acceptsUpgrade("ic2:fluid_ejector_upgrade"));
            assertFalse(layout.acceptsUpgrade("ic2:fluid_pulling_upgrade"));
            assertFalse(layout.acceptsUpgrade("other:transformer_upgrade"));
        }
    }

    @Test void pumpReservesTheFullCycleAndScalesProgressOnUpgrade() {
        var base = PumpProfile.BASE;
        assertEquals(new PumpProfile(20, 1, 40), base);
        assertTrue(base.hasReserve(20));
        assertFalse(base.hasReserve(19));
        var faster = PumpProfile.of(1, 1);
        assertEquals(new PumpProfile(14, 2, 10048), faster);
        assertEquals(7, faster.rescale(10, 20));
        assertEquals(14, faster.rescale(20, 20));
        assertEquals(10, base.rescale(7, 14));
        assertThrows(IllegalArgumentException.class, () -> base.rescale(15, 14));
        var extreme = PumpProfile.of(256, 0);
        assertEquals(1, extreme.ticks());
        assertEquals(Integer.MAX_VALUE, extreme.capacity());
        assertFalse(extreme.hasReserve(Integer.MAX_VALUE - 1));
        assertThrows(IllegalArgumentException.class, () -> PumpProfile.of(-1, 0));
    }
}
