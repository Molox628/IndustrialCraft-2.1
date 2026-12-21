package ic2.port.energy;

import ic2.api.energy.ElectricDevice;
import ic2.api.energy.EnergyNode;
import ic2.api.energy.Side;
import ic2.port.energy.EnergyGrid.Point;
import java.util.*;
import org.junit.jupiter.api.Test;

import static ic2.port.energy.PowerUnit.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class EnergyGridTest {
    private static final class Port implements EnergyNode {
        final int source, sink, capacity;
        int energy;
        Port(int source, int sink, int capacity, int energy) {
            this.source = source;
            this.sink = sink;
            this.capacity = capacity;
            this.energy = energy;
        }
        @Override public int sourceTier() { return source; }
        @Override public int sinkTier() { return sink; }
        @Override public int availableEu() { return energy; }
        @Override public int demandedEu() { return capacity - energy; }
        @Override public void extractEu(int eu) {
            assertTrue(eu > 0 && eu <= energy);
            energy -= eu;
        }
        @Override public void insertEu(int eu) {
            assertTrue(eu > 0 && eu <= demandedEu());
            energy += eu;
        }
    }

    private static Port source(int tier, int eu) { return new Port(tier, -1, eu, eu); }
    private static Port sink(int tier, int limit) { return new Port(-1, tier, limit, 0); }
    private static Point point(int x, int z) { return new Point(x, 0, z); }
    private static Cable cable(String name) { return Objects.requireNonNull(Cable.TYPES.get(name + "_cable")); }

    private static Map<Point, EnergyNode> line(EnergyNode... nodes) {
        var map = new LinkedHashMap<Point, EnergyNode>();
        for (int x = 0; x < nodes.length; x++) map.put(point(x, 0), nodes[x]);
        return map;
    }

    @Test void packetAndInsulationLimits() {
        assertEquals(14, Cable.TYPES.size());
        int[] sizes = {8, 32, 128, 512, 2048, 8192};
        for (int i = 0; i < sizes.length; i++) {
            assertEquals(sizes[i], EnergyNode.packetSize(i));
            assertEquals(i, EnergyNode.tierFor(sizes[i]));
            assertEquals(i + 1, EnergyNode.tierFor(sizes[i] + 1));
        }
        assertEquals(Integer.MAX_VALUE, EnergyNode.packetSize(258));
        assertEquals(14, EnergyNode.tierFor(Integer.MAX_VALUE));
        assertTrue(new EnergyGrid().tick(line(source(4, 2048), sink(64, 2048)), 0, true, true).overloaded.isEmpty());
        assertEquals(8, cable("tin").absorption());
        assertEquals(128, cable("insulated_copper").absorption());
        assertEquals(512, cable("double_insulated_gold").absorption());
        assertEquals(2048, cable("triple_insulated_iron").absorption());
        assertThrows(IllegalArgumentException.class, () -> new Cable(Cable.Material.TIN, 2));
        assertThrows(IllegalArgumentException.class, () -> EnergyNode.packetSize(-1));
    }

    @Test void leastLossPathAroundLoopDoesNotSurviveMissingCable() {
        var grid = new EnergyGrid();
        var sink = sink(1, 1000);
        var iron = cable("iron");
        var nodes = line(source(1, 320), iron, iron, iron, sink);
        for (int i = 0; i <= 4; i++) nodes.put(point(i, 1), cable("glass"));
        assertEquals(32, grid.tick(nodes, 1, true, true).delivered);
        nodes.remove(point(2, 1));
        assertEquals(30, grid.tick(nodes, 2, true, true).delivered);
        nodes.remove(point(2, 0));
        assertEquals(0, grid.tick(nodes, 3, true, true).delivered);
        nodes.put(point(2, 1), cable("glass"));
        assertEquals(32, grid.tick(nodes, 4, true, true).delivered);
        assertEquals(94, sink.energy);
    }

    @Test void floorLossPerPulseOrCarryFractionUntilNextTick() {
        for (boolean round : List.of(true, false)) {
            var grid = new EnergyGrid();
            Port source = source(1, 320), sink = sink(1, 320);
            var nodes = line(source, cable("tin"), sink);
            long totalLoss = 0;
            for (int i = 0; i < 10; i++) totalLoss += grid.tick(nodes, i, round, true).lost;
            assertEquals(round ? 0 : 2, totalLoss);
            assertEquals(320, source.energy + sink.energy + totalLoss);
        }
    }

    @Test void splitsPacketAndChargesLossOnEachPath() {
        Port source = source(1, 32), first = sink(1, 10), second = sink(1, 20);
        Cable c = cable("detector");
        var nodes = line(source, c, c, first);
        nodes.put(point(2, 1), second);
        var grid = new EnergyGrid();
        var report = grid.tick(nodes, 0, true, true);
        assertEquals(10, first.energy);
        assertEquals(20, second.energy);
        assertEquals(2, report.lost);
        assertEquals(30, report.conducted.get(point(1, 0)));
        assertEquals(0, source.energy);
    }

    @Test void reactorPortsShareOneBudgetAndStorageCannotForwardFreshEnergy() {
        var grid = new EnergyGrid();
        Port reactor = source(5, 30000), a = sink(5, 9000), b = sink(5, 9000);
        var ports = line(a, reactor, reactor, reactor, b);
        assertEquals(8192, grid.tick(ports, 1, true, true).delivered);
        assertEquals(8192, a.energy + b.energy);
        assertEquals(30000 - 8192, reactor.energy);

        PowerUnit battery = new PowerUnit(CESU);
        battery.configure(Side.EAST, false);
        var nodes = line(source(2, 128), battery, sink(2, 128));
        assertEquals(128, grid.tick(nodes, 1, true, true).delivered);
        assertEquals(128, battery.energy());
        assertEquals(128, grid.tick(nodes, 2, true, true).delivered);
        assertEquals(0, battery.energy());
    }

    @Test void facesRejectReverseFeedAndTallyMultipleProducers() {
        var grid = new EnergyGrid();
        PowerUnit battery = new PowerUnit(CESU);
        battery.configure(Side.WEST, false);
        var nodes = line(source(2, 128), battery, sink(2, 128));
        assertEquals(0, grid.tick(nodes, 1, true, true).delivered);
        battery.configure(Side.EAST, false);
        battery.restore(CESU.capacity - 155, 0);
        nodes.put(point(1, 1), source(2, 128));
        nodes.remove(point(2, 0));
        assertEquals(155, grid.tick(nodes, 2, true, true).delivered);
        assertEquals(CESU.capacity, battery.energy());
    }

    @Test void overloadUsesActualPulseWithIndependentConductorThreshold() {
        var grid = new EnergyGrid();
        var small = grid.tick(line(source(2, 128), cable("tin"), sink(1, 32)), 1, true, true);
        assertTrue(small.melted.isEmpty());
        assertTrue(small.overloaded.isEmpty());
        assertEquals(24, small.exposures.getFirst().excess().get(point(1, 0)));
        var edge = grid.tick(line(source(2, 33), cable("insulated_tin"), sink(2, 128)), 1, true, true);
        assertTrue(edge.melted.isEmpty());
        var melt = grid.tick(line(source(2, 34), cable("tin"), sink(1, 128)), 1, true, true);
        assertEquals(Set.of(point(1, 0)), melt.melted);
        assertTrue(melt.overloaded.isEmpty());
        var overload = grid.tick(line(source(2, 128), cable("insulated_copper"), sink(1, 128)), 1, true, true);
        assertEquals(Map.of(point(2, 0), 128), overload.overloaded);
        assertTrue(overload.exposures.isEmpty());
        var safe = grid.tick(line(source(2, 128), cable("tin"), sink(1, 128)), 1, true, false);
        assertEquals(128, safe.delivered);
        assertTrue(safe.exposures.isEmpty() && safe.melted.isEmpty() && safe.overloaded.isEmpty());
    }

    @Test void transformerStepDownAndRedstoneStepUpForEveryTier() {
        for (var kind : List.of(LV_TRANSFORMER, MV_TRANSFORMER, HV_TRANSFORMER, EV_TRANSFORMER)) {
            var transformer = new PowerUnit(kind);
            int pulse = EnergyNode.packetSize(kind.tier + 1);
            transformer.configure(Side.WEST, false);
            transformer.restore(pulse, 0);
            assertEquals(4, transformer.sourcePackets());
            assertTrue(transformer.acceptsFrom(Side.WEST));
            assertFalse(transformer.emitsTo(Side.WEST));
            var low = sink(kind.tier, pulse);
            var report = new EnergyGrid().tick(line(transformer, low), 0, true, true);
            assertEquals(pulse, report.delivered);
            assertTrue(report.overloaded.isEmpty());
            transformer.configure(Side.WEST, true);
            transformer.insertEu(pulse - 1);
            assertEquals(0, transformer.availableEu());
            transformer.insertEu(1);
            assertEquals(1, transformer.sourcePackets());
            assertEquals(kind.tier + 1, transformer.sourceTier());
            assertTrue(transformer.acceptsFrom(Side.EAST));
            assertTrue(transformer.emitsTo(Side.WEST));
            var high = sink(kind.tier + 1, pulse);
            assertEquals(pulse, new EnergyGrid().tick(line(high, transformer), 0, true, true).delivered);
            transformer.cycleMode();
            assertFalse(transformer.stepUp());
            transformer.cycleMode();
            transformer.configure(Side.WEST, false);
            assertTrue(transformer.stepUp());
        }
    }

    @Test void persistentUnitsValidateStateAndMarkOnlyRealTransfers() {
        int[] changes = {0};
        var unit = new PowerUnit(MFE, () -> changes[0]++);
        unit.restore(512, 5);
        unit.configure(Side.UP, true);
        assertEquals(0, unit.availableEu());
        unit.configure(Side.UP, false);
        assertEquals(512, unit.availableEu());
        unit.extractEu(512);
        unit.insertEu(0);
        unit.insertEu(1);
        assertEquals(2, changes[0]);
        assertThrows(IllegalArgumentException.class, () -> unit.restore(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> unit.restore(MFE.capacity + 1, 0));
        assertThrows(IllegalArgumentException.class, () -> unit.restore(0, 7));
        assertThrows(IllegalArgumentException.class, () -> unit.extractEu(2));
        assertEquals(1, unit.energy());
        assertEquals(5, unit.mode());
        unit.restore(MFE.capacity - 20 * 512, 1);
        assertTrue(unit.redstoneOutput());
        unit.restore(511, 4);
        assertTrue(unit.redstoneOutput());
        unit.restore(512, 4);
        assertFalse(unit.redstoneOutput());
    }

    @Test void batBoxRedstoneThresholds() {
        int capacity = 40000, packet = 32;
        assertFalse(PowerUnit.redstoneOutput(0, 0, capacity, packet));
        assertTrue(PowerUnit.redstoneOutput(1, 39360, capacity, packet));
        assertTrue(PowerUnit.redstoneOutput(2, 33, capacity, packet));
        assertFalse(PowerUnit.redstoneOutput(3, 39968, capacity, packet));
        assertTrue(PowerUnit.redstoneOutput(4, 31, capacity, packet));
        assertFalse(PowerUnit.outputEnabled(5, true, 320, capacity, packet));
        assertTrue(PowerUnit.outputEnabled(5, false, 320, capacity, packet));
        assertFalse(PowerUnit.outputEnabled(6, true, 39360, capacity, packet));
        assertTrue(PowerUnit.outputEnabled(6, true, 39361, capacity, packet));
    }

    @Test void automaticHotbarModesAndBatteryIndicatorStages() {
        int count = 0;
        for (var battery : Battery.values()) {
            int scheduled = 0;
            for (int tick = 0; tick < 10; tick++) {
                if (battery.active(tick, 0)) scheduled++;
                assertEquals(battery.active(tick, 0), battery.active(tick, 2));
                assertFalse(battery.active(tick, 1));
            }
            if (battery.automatic()) count++;
            assertEquals(battery.automatic() ? battery.tier() : 0, scheduled);
            for (int level = 0; level <= 4; level++) assertEquals(level, battery.stage(battery.capacity() / 4 * level));
        }
        assertEquals(4, count);
    }

    @Test void deviceTransfersRespectTierRateCapacityAndDirection() {
        for (var cell : Battery.values()) {
            assertEquals(cell.transferLimit(), Battery.transfer(cell, cell.tier(), 0, Integer.MAX_VALUE, false));
            assertEquals(0, Battery.transfer(cell, cell.tier() - 1, 50, 1000, true));
            assertEquals(50, Battery.transfer(cell, cell.tier(), 50, 1000, true));
            assertEquals(7, Battery.transfer(cell, cell.tier(), cell.capacity() - 7, 500, false));
        }
        ElectricDevice tool = new ElectricDevice() {
            public int tier() { return 1; }
            public int transferLimit() { return 50; }
            public int capacity() { return 600; }
        };
        assertEquals(50, Battery.transfer(tool, 1, 10, 100, false));
        assertEquals(0, Battery.transfer(tool, 1, 10, 100, true));
    }
}
