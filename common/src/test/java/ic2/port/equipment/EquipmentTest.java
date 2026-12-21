package ic2.port.equipment;

import ic2.port.energy.Battery;
import java.util.*;
import org.junit.jupiter.api.Test;

import static ic2.port.equipment.Gear.*;
import static org.junit.jupiter.api.Assertions.*;

class EquipmentTest {
    @Test void drillsAndScannersMatchExperimentalCharges() {
        assertEquals(27, Gear.values().length);
        assertEquals(27, Arrays.stream(Gear.values()).map(Gear::id).distinct().count());
        assertEquals(600, DRILL.capacity() / DRILL.cost);
        assertEquals(375, DIAMOND_DRILL.capacity() / DIAMOND_DRILL.cost);
        assertEquals(375, IRIDIUM_DRILL.capacity() / IRIDIUM_DRILL.cost);
        assertEquals(0, Battery.transfer(IRIDIUM_DRILL, 2, 0, 5000, false));
        assertEquals(1000, Battery.transfer(IRIDIUM_DRILL, 3, 0, 5000, false));
        assertEquals(0, Battery.transfer(IRIDIUM_DRILL, 3, 1000, 5000, true));
        assertEquals(6, SCANNER.scannerRadius());
        assertEquals(12, ADVANCED_SCANNER.scannerRadius());
        assertEquals(50, SCANNER.cost);
        assertEquals(250, ADVANCED_SCANNER.cost);
    }

    @Test void onlyBatteryPacksSupplyEnergy() {
        for (var gear : Gear.values()) {
            int amount = Battery.transfer(gear, 4, gear.capacity(), 1, true);
            assertEquals(Set.of(BATPACK, ADVANCED_BATPACK, ENERGY_PACK, LAPPACK).contains(gear) ? 1 : 0, amount, gear.id());
        }
    }

    @Test void armourConsumesEuOnlyOnAbsorbedDamage() {
        var hit = SuitProtection.apply(4, false, false, Map.of(NANO_CHESTPLATE, 100000));
        assertEquals(2.56, hit.remaining(), 1e-6);
        assertEquals(Map.of(NANO_CHESTPLATE, 5000), hit.drain());
        var exhausted = SuitProtection.apply(4, false, false, Map.of(NANO_CHESTPLATE, 5000));
        assertEquals(2.56, exhausted.remaining(), 1e-6);
        assertEquals(Map.of(NANO_CHESTPLATE, 5000), exhausted.drain());
        var bypass = SuitProtection.apply(4, false, true, Map.of(NANO_CHESTPLATE, 100000));
        assertEquals(4, bypass.remaining());
        assertTrue(bypass.drain().isEmpty());
    }

    @Test void completeSuitsHaveDistinctProtectionAndFallRules() {
        var nano = Map.of(NANO_HELMET, 100000, NANO_CHESTPLATE, 100000, NANO_LEGGINGS, 100000, NANO_BOOTS, 100000);
        var quantum = Map.of(QUANTUM_HELMET, 100000, QUANTUM_CHESTPLATE, 100000,
                QUANTUM_LEGGINGS, 100000, QUANTUM_BOOTS, 100000);
        var hit = SuitProtection.apply(10, false, false, nano);
        assertEquals(1, hit.remaining(), 1e-6);
        assertEquals(35000, hit.drain().values().stream().mapToInt(Integer::intValue).sum());
        var high = SuitProtection.apply(10, false, false, quantum);
        assertEquals(0, high.remaining());
        int cost = high.drain().values().stream().mapToInt(Integer::intValue).sum();
        assertEquals(160000, cost);
        assertEquals(6, SuitProtection.apply(6, true, true, nano).remaining());
        assertEquals(5, SuitProtection.apply(5, true, true, quantum).remaining());
        assertEquals(30000, SuitProtection.cushion(9, NANO_BOOTS, 30000, 0).eu());
        assertFalse(SuitProtection.cushion(11, NANO_BOOTS, 50000, 0).cancelled());
        assertTrue(SuitProtection.cushion(10, QUANTUM_BOOTS, 0, 0).cancelled());
    }

    @Test void laserModesCycleAndUnbreakableBlocksStopTheBeam() {
        int[] costs = {1250, 100, 5000, 3000, 2500, 10000, 5000, 3000};
        var mode = LaserSetting.MINING;
        for (int i = 0; i < costs.length; i++) {
            assertEquals(LaserSetting.from(i), mode);
            assertEquals(i == 3 || i == 7, mode.aimed());
            assertEquals(costs[i], mode.cost);
            assertTrue(mode.remaining(mode.power, -1) < 0);
            assertEquals(mode.power - 1, mode.remaining(mode.power, 1.5));
            mode = mode.next();
        }
        assertEquals(LaserSetting.MINING, mode);
        assertEquals(LaserSetting.MINING, LaserSetting.from(-2));
        assertEquals(LaserSetting.MINING, LaserSetting.from(9));
    }
}
