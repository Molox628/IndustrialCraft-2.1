package ic2.port.energy;

import ic2.api.energy.EnergyLoss;
import ic2.api.energy.EnergyNode;
import ic2.api.energy.NodeStats;
import ic2.api.energy.Side;
import ic2.port.energy.EnergyGrid.Point;
import java.util.*;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Exercise the whole-EU API, including the optional unrounded loss mode, without a game process. */
class EnergyAccountingTest {
    private static final Point ORIGIN = new Point(0, 0, 0);
    private static final Point WIRE = new Point(1, 0, 0);
    private static final Point TARGET = new Point(2, 0, 0);
    private static final Cable COPPER = new Cable(Cable.Material.COPPER, 1);

    private static class Unit implements EnergyNode {
        int stored, capacity, output, input, packets = 1, mask;
        int spent, received, reads;

        Unit(int energy, int capacity, int output, int input, int mask) {
            stored = energy;
            this.capacity = capacity;
            this.output = output;
            this.input = input;
            this.mask = mask;
        }

        @Override public int availableEu() { reads++; return stored; }
        @Override public int demandedEu() { return capacity - stored; }
        @Override public int sourceTier() { return output; }
        @Override public int sourcePackets() { return packets; }
        @Override public int sinkTier() { return input; }
        @Override public boolean emitsTo(Side side) { return (mask & 1 << side.ordinal()) != 0; }
        @Override public boolean acceptsFrom(Side side) { return !emitsTo(side); }
        @Override public void extractEu(int amount) {
            assertTrue(amount > 0 && amount <= stored);
            spent += amount;
            stored -= amount;
        }
        @Override public void insertEu(int amount) {
            assertTrue(amount > 0 && amount <= capacity - stored);
            received += amount;
            stored += amount;
        }
    }

    private static class Source extends Unit implements EnergyLoss.Owner {
        private final EnergyLoss loss = new EnergyLoss();
        Source(int eu) { super(eu, eu, 1, -1, 63); }
        @Override public EnergyLoss outputLoss() { return loss; }
    }

    private static Unit sink() { return new Unit(0, 5000, -1, 2, 0); }
    private static Map<Point, EnergyNode> line(EnergyNode source, Cable cable, EnergyNode sink) {
        return Map.of(ORIGIN, source, WIRE, cable, TARGET, sink);
    }

    @Test void smallPacketsPayAccumulatedLossWithoutPermanentStall() {
        for (var type : Cable.Material.values()) {
            var cable = new Cable(type, type.maxInsulation);
            var grid = new EnergyGrid();
            var source = new Source(1);
            var sink = sink();
            var nodes = line(source, cable, sink);
            for (int tick = 1; tick <= 1000; tick++) {
                source.stored = 1;
                var report = grid.tick(nodes, tick, false, true);
                assertEquals(1, report.delivered + report.lost, type.name());
                int losses = (type.loss + 2) * tick;
                assertEquals(losses % 1000, source.loss.milliEu(), type.name());
                assertEquals(tick - losses / 1000, sink.stored, type.name());
                assertEquals(tick, source.spent);
            }
        }
    }

    @Test void debtSurvivesDisconnectAndRestartButNotReplacement() {
        var grid = new EnergyGrid();
        var producer = new Source(192);
        var sink = sink();
        for (int i = 0; i < 4; i++) grid.tick(line(producer, COPPER, sink), i, false, true);
        assertEquals(808, producer.loss.milliEu());
        grid.tick(Map.of(ORIGIN, producer, TARGET, sink), 5, false, true);
        grid.tick(Map.of(ORIGIN, producer, WIRE, COPPER), 6, false, true);
        grid.tick(Map.of(WIRE, COPPER, TARGET, sink), 7, false, true);
        assertEquals(128, producer.spent);
        assertEquals(808, producer.loss.milliEu());
        var restored = new Source(producer.stored);
        restored.loss.restore(producer.loss.milliEu());
        grid = new EnergyGrid();
        assertEquals(31, grid.tick(line(restored, COPPER, sink), 8, false, true).delivered);
        assertEquals(10, restored.loss.milliEu());
        assertEquals(32, grid.tick(line(new Source(32), COPPER, sink), 9, false, true).delivered);
        for (int bad : new int[] {-1, 1000, Integer.MAX_VALUE, Integer.MIN_VALUE}) {
            restored.loss.restore(bad);
            assertEquals(0, restored.loss.milliEu());
        }
    }

    @Test void compatibilityAccountsBelongToActualObjectsAndNotCoordinates() {
        var grid = new EnergyGrid();
        var producer = new Unit(160, 160, 1, -1, 63);
        var sink = sink();
        var nodes = line(producer, COPPER, sink);
        for (int i = 0; i < 4; i++) grid.tick(nodes, i, false, true);
        var fresh = new Unit(32, 32, 1, -1, 63);
        assertEquals(32, grid.tick(line(fresh, COPPER, sink), 4, false, true).delivered);
        assertEquals(1, grid.routeSearches(), "same topology must not require a new route");
    }

    @Test void aDetachedFirstPortDoesNotResetAnUnpersistedAddOnSource() {
        var grid = new EnergyGrid();
        var producer = new Unit(160, 160, 1, -1, 63);
        var other = new Point(-9, 0, 0);
        var nodes = new LinkedHashMap<Point, EnergyNode>();
        nodes.put(other, producer);
        nodes.putAll(line(producer, COPPER, sink()));
        for (int i = 0; i < 4; i++) grid.tick(nodes, i, false, true);
        nodes.remove(other);
        assertEquals(31, grid.tick(nodes, 4, false, true).delivered);
        assertEquals(160, producer.spent);
    }

    @Test void aRejectedOrTooWeakPulseNeverPaysCableLoss() {
        var grid = new EnergyGrid();
        var source = new Source(1);
        source.loss.restore(808);
        var reject = new Unit(0, 1000, -1, 1, 0) {
            @Override public int injectEnergy(Side side, int amount, int tier, boolean simulate) {
                assertTrue(simulate);
                assertEquals(Side.EAST, side);
                assertEquals(-1, tier);
                return amount;
            }
        };
        assertEquals(0, grid.tick(line(source, COPPER, reject), 0, false, true).lost);
        assertEquals(808, source.loss.milliEu());
        assertEquals(0, source.spent);
        var iron = new Cable(Cable.Material.IRON, 3);
        var sink = sink();
        var line = Map.<Point, EnergyNode>of(ORIGIN, source, WIRE, iron, TARGET, iron, new Point(3, 0, 0), sink);
        for (int i = 0; i < 8; i++) assertEquals(0, grid.tick(line, i, false, true).lost);
        assertEquals(0, source.spent);
        assertEquals(808, source.loss.milliEu());
        source.stored = 32;
        var pulse = grid.tick(line, 10, false, true);
        assertEquals(30, pulse.delivered);
        assertEquals(2, pulse.lost);
        assertEquals(410, source.loss.milliEu());
    }

    @Test void directedInjectionRejectsOnlyPartOfThePacket() {
        for (Side face : Side.values()) {
            var source = new Source(32);
            var sink = new Unit(0, 1000, -1, 1, 0) {
                @Override public int injectEnergy(Side from, int amount, int tier, boolean simulate) {
                    assertEquals(face.opposite(), from);
                    assertEquals(1, tier);
                    assertFalse(simulate);
                    insertEu(13);
                    return amount - 13;
                }
            };
            Point target = ORIGIN.relative(face.opposite()).relative(face.opposite());
            var nodes = Map.<Point, EnergyNode>of(ORIGIN, source, ORIGIN.relative(face.opposite()), COPPER, target, sink);
            var report = new EnergyGrid().tick(nodes, 0, false, true);
            assertEquals(13, report.delivered);
            assertEquals(13, source.spent);
            assertEquals(202, source.loss.milliEu());
            assertEquals(new NodeStats(0, 13, 1), report.stats(ORIGIN));
            assertEquals(new NodeStats(13, 0, 1), report.stats(target));
            assertNull(report.measurement(target), "an API query does not install a meter");
        }
    }

    @Test void aSplitPacketMustStillReachItsSecondSinkAfterTheFirstPathsFractionalLoss() {
        for (int offer : List.of(11, 32)) {
            var source = new Source(offer);
            var first = sink();
            first.capacity = 10;
            var second = sink();
            var branches = new LinkedHashMap<>(line(source, COPPER, first));
            branches.put(new Point(-1, 0, 0), new Cable(Cable.Material.IRON, 3));
            branches.put(new Point(-2, 0, 0), second);
            var report = new EnergyGrid().tick(branches, 0, false, true);
            assertEquals(10, first.received);
            if (offer == 11) {
                // 11 - 10.202 leaves 0.798 EU. This cannot cover the other path's 0.802 EU.
                assertEquals(1, source.stored);
                assertEquals(0, second.received);
                assertEquals(0, report.lost);
                assertEquals(202, source.loss.milliEu());
                assertEquals(10, report.stats(ORIGIN).energyOut());
            } else {
                assertEquals(0, source.stored);
                assertEquals(21, second.received);
                assertEquals(1, report.lost);
                assertEquals(4, source.loss.milliEu());
                assertEquals(30.996, report.stats(ORIGIN).energyOut(), 1e-8);
            }
        }
    }

    @Test void chargedLossAndSharedBudgetFollowTheMainEndpointAcrossPortChanges() {
        var source = new Source(320);
        var grid = new EnergyGrid();
        var otherPort = new Point(-5, 0, 0);
        var sink = sink();
        var nodes = new LinkedHashMap<Point, EnergyNode>();
        nodes.put(otherPort, source);
        nodes.putAll(line(source, COPPER, sink));
        for (int i = 0; i < 4; i++) {
            var report = grid.tick(nodes, i, false, true);
            assertEquals(report.stats(ORIGIN), report.stats(otherPort));
            assertEquals(32, report.delivered);
        }
        assertEquals(4, source.reads);
        nodes.remove(otherPort);
        assertEquals(31, grid.tick(nodes, 4, false, true).delivered);
        assertEquals(10, source.loss.milliEu());
        assertEquals(160, source.spent);
    }

    @Test void cachedPathsDoNotRetainAmountsMeterReadingsOrMeltdownPeaks() {
        var source = new Source(512);
        source.output = 2;
        var sink = sink();
        var grid = new EnergyGrid();
        var nodes = line(source, new Cable(Cable.Material.TIN, 1), sink);
        var first = grid.tick(nodes, 0, true, true);
        assertEquals(Set.of(WIRE), first.melted);
        sink.capacity = sink.stored + 13;
        var second = grid.tick(nodes, 1, true, true);
        assertEquals(13, second.delivered);
        assertTrue(second.melted.isEmpty());
        assertTrue(second.exposures.isEmpty());
        assertEquals(new NodeStats(128, 128, 2), first.stats(WIRE));
        assertEquals(new NodeStats(13, 13, 1), second.stats(WIRE));
        assertEquals(NodeStats.IDLE, grid.tick(nodes, 2, true, true).stats(WIRE));
        assertEquals(1, grid.routeSearches());
    }
}
