package ic2.port.handheld;

import ic2.api.energy.EnergyNode;
import ic2.port.energy.Cable;
import ic2.port.energy.EnergyGrid;
import ic2.port.energy.EnergyGrid.Point;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MeterReadoutTest {
    private static final class Port implements EnergyNode {
        int eu;
        final int tier, capacity;
        Port(int eu, int tier, int capacity) { this.eu = eu; this.tier = tier; this.capacity = capacity; }
        @Override public int sourceTier() { return tier; }
        @Override public int sinkTier() { return capacity == 0 ? -1 : 14; }
        @Override public int availableEu() { return eu; }
        @Override public int demandedEu() { return capacity - eu; }
        @Override public void extractEu(int value) { eu -= value; }
        @Override public void insertEu(int value) { eu += value; }
    }
    private static final Point FROM = new Point(0, 0, 0), WIRE = new Point(1, 0, 0), SINK = new Point(2, 0, 0);

    private static EnergyGrid.Measurement incoming(int amount) {
        var nodes = Map.<Point, EnergyNode>of(FROM, new Port(amount, 14, 0),
                WIRE, new Port(0, -1, Integer.MAX_VALUE));
        return new EnergyGrid().tick(nodes, 0, true, true, Set.of(WIRE)).measurement(WIRE);
    }

    @Test void creditAfterLossButMeasurePeakBeforeLoss() {
        var source = new Port(32, 1, 0);
        var sink = new Port(0, -1, 8);
        var second = new Point(2, 0, 0);
        var end = new Point(3, 0, 0);
        var wire = Cable.TYPES.get("iron_cable");
        var bypass = new Point(0, 0, 1);
        var nodes = Map.<Point, EnergyNode>of(FROM, source, WIRE, wire, second, wire, end, sink, bypass, wire);
        var report = new EnergyGrid().tick(nodes, 0, true, true, nodes.keySet());
        assertEquals(1, report.lost);
        assertEquals(23, source.eu);
        assertEquals(8, report.measurement(FROM).output());
        assertEquals(0, report.measurement(FROM).input());
        assertEquals(8, report.measurement(end).input());
        assertEquals(0, report.measurement(end).output());
        for (var point : Set.of(WIRE, second)) {
            assertEquals(8, report.measurement(point).input());
            assertEquals(8, report.measurement(point).output());
            assertEquals(1, report.measurement(point).voltage());
        }
        assertEquals(0, report.measurement(bypass).input());
        assertEquals(0, report.measurement(bypass).voltage());
        assertEquals(1, report.measurement(end).voltage());
    }

    @Test void disjointPortsShareAReactorReadingWithoutDuplicatingOutput() {
        var extra = new Point(1, 1, 0);
        var source = new Port(128, 2, 0);
        var nodes = new LinkedHashMap<Point, EnergyNode>();
        nodes.put(FROM, source);
        nodes.put(extra, source);
        nodes.put(WIRE, new Port(0, -1, 1000));
        var grid = new EnergyGrid();
        var report = grid.tick(nodes, 0, true, false, nodes.keySet());
        assertEquals(128, report.measurement(FROM).output());
        assertEquals(128, report.measurement(extra).output());
        assertNull(report.measurement(SINK));
        assertEquals(0, source.eu);
        assertEquals(0, grid.tick(nodes, 1, true, false, Set.of(extra)).measurement(extra).output());
    }

    @Test void fourModesResetAndCountIdleTicks() {
        var meter = new MeterReadout();
        var nodes = Map.<Point, EnergyNode>of(FROM, new Port(128, 2, 0), WIRE, new Port(0, -1, 128));
        var outgoing = new EnergyGrid().tick(nodes, 0, true, false, Set.of(FROM)).measurement(FROM);
        var signal = incoming(32);
        meter.sample(signal);
        for (int i = 1; i < 20; i++) meter.sample(incoming(0));
        assertEquals(1, meter.seconds());
        assertEquals(0, meter.min());
        assertEquals(32, meter.max());
        assertEquals(1.6, meter.average(), 1e-12);
        assertTrue(meter.select(1));
        meter.sample(outgoing);
        assertEquals(128, meter.average());
        assertTrue(meter.select(2));
        meter.sample(outgoing);
        meter.sample(signal);
        assertEquals(-128, meter.min());
        assertEquals(32, meter.max());
        assertEquals(-48, meter.average());
        assertTrue(meter.select(3));
        meter.sample(outgoing);
        assertEquals(2, meter.average());
        assertFalse(meter.select(-1));
        assertFalse(meter.select(5));
        assertTrue(meter.select(MeterReadout.RESET));
        assertEquals(MeterReadout.Mode.VOLTAGE, meter.mode());
        assertEquals(0, meter.average());
        assertEquals(0, meter.seconds());
    }

    @Test void originalVoltageIsSignedAndThePeakIsNotTheSum() {
        assertEquals(0, incoming(0).voltage());
        assertEquals(-1, incoming(1).voltage());
        assertEquals(-1, incoming(2).voltage());
        assertEquals(0, incoming(3).voltage());
        assertEquals(0, incoming(8).voltage());
        assertEquals(1, incoming(9).voltage());
        var nodes = Map.<Point, EnergyNode>of(FROM, new Port(20, 1, 0), WIRE, new Port(0, -1, 80),
                SINK, new Port(24, 1, 0));
        var stats = new EnergyGrid().tick(nodes, 0, true, true, Set.of(WIRE)).measurement(WIRE);
        assertEquals(44, stats.input());
        assertEquals(1, stats.voltage());
    }

    @Test void menuRoundTripsSignedShortsAndSixDigitPrefixes() {
        var meter = new MeterReadout();
        var client = new MeterReadout();
        meter.select(2);
        meter.sample(incoming(1_230_004));
        meter.sample(incoming(7));
        meter.sample(incoming(10));
        for (int i = 0; i < MeterReadout.FIELDS; i++) client.word(i, (short)meter.word(i));
        assertEquals(meter.mode(), client.mode());
        assertEquals(meter.average(), client.average());
        assertEquals(meter.max(), client.max());
        assertEquals(meter.min(), client.min());
        assertEquals("0 ", MeterReadout.format(0));
        assertEquals("-1.23457 k", MeterReadout.format(-1234.567));
        assertEquals("12.5 m", MeterReadout.format(.0125));
        assertEquals("1.23 M", MeterReadout.format(1_230_004));
    }
}
