package ic2.port.energy;

import ic2.api.energy.EnergyLoss;
import ic2.api.energy.EnergyNode;
import ic2.api.energy.NodeStats;
import ic2.api.energy.Side;
import ic2.port.energy.EnergyGrid.Point;
import java.util.*;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EnergyTopologyTest {
    private static final Cable COPPER = new Cable(Cable.Material.COPPER, 1);
    private static final Cable IRON = new Cable(Cable.Material.IRON, 3);

    private static class Terminal implements EnergyNode, EnergyLoss.Owner {
        final int before, in, out, count, faces;
        final EnergyLoss loss = new EnergyLoss();
        int eu, sent, got;

        Terminal(int eu, int in, int out, int count, int faces, int residue) {
            this.before = this.eu = eu;
            this.in = in;
            this.out = out;
            this.count = count;
            this.faces = faces;
            loss.restore(residue);
        }
        @Override public EnergyLoss outputLoss() { return loss; }
        @Override public int sourceTier() { return out; }
        @Override public int sinkTier() { return in; }
        @Override public int sourcePackets() { return count; }
        @Override public int availableEu() { return eu; }
        @Override public int demandedEu() { return 5000 - eu; }
        @Override public boolean emitsTo(Side side) { return (faces & 1 << side.ordinal()) != 0; }
        @Override public boolean acceptsFrom(Side side) { return !emitsTo(side); }
        @Override public void extractEu(int amount) { sent += amount; eu -= amount; }
        @Override public void insertEu(int amount) { got += amount; eu += amount; }
        Terminal copy() { return new Terminal(before, in, out, count, faces, loss.milliEu()); }
    }

    private static Point p(int x, int z) { return new Point(x, 0, z); }

    @Test void anIsolatedRedstoneGateDoesNotInvalidateAnotherCircuit() {
        var grid = new EnergyGrid();
        var nodes = new LinkedHashMap<Point, EnergyNode>();
        for (int z : List.of(0, 5)) {
            nodes.put(p(0, z), new Terminal(5000, -1, 1, 1, 63, 0));
            nodes.put(p(1, z), COPPER);
            nodes.put(p(2, z), new Terminal(0, 1, -1, 0, 0, 0));
        }
        assertEquals(64, grid.tick(nodes, 0, true, true).delivered);
        assertEquals(2, grid.routeSearches());
        for (int tick = 1; tick <= 100; tick++) {
            if ((tick & 1) == 1) nodes.remove(p(1, 5));
            else nodes.put(p(1, 5), COPPER);
            assertEquals((tick & 1) == 1 ? 32 : 64, grid.tick(nodes, tick, true, true).delivered);
            assertEquals(2 + tick, grid.routeSearches());
        }
    }

    @Test void anUnconnectedPrimaryPortDoesNotHideChangesNearASecondaryPort() {
        var grid = new EnergyGrid();
        var nodes = new LinkedHashMap<Point, EnergyNode>();
        var producer = new Terminal(1000, -1, 1, 1, 63, 0);
        nodes.put(p(-90, 3), producer);
        nodes.put(p(0, 0), producer);
        nodes.put(p(1, 0), COPPER);
        nodes.put(p(2, 0), IRON);
        nodes.put(p(3, 0), new Terminal(0, 1, -1, 0, 0, 0));
        assertEquals(31, grid.tick(nodes, 0, true, true).delivered);
        nodes.remove(p(2, 0));
        assertEquals(0, grid.tick(nodes, 1, true, true).delivered);
        nodes.put(p(2, 0), COPPER);
        assertEquals(32, grid.tick(nodes, 2, true, true).delivered);
        nodes.put(p(1, 0), COPPER.recolor(Paint.RED));
        nodes.put(p(2, 0), COPPER.recolor(Paint.BLUE));
        assertEquals(0, grid.tick(nodes, 3, true, true).delivered);
        nodes.put(p(1, 0), COPPER);
        assertEquals(32, grid.tick(nodes, 4, true, true).delivered);
    }

    @Test void physicalPortsHaveIndependentFacesAndOneBudget() {
        var grid = new EnergyGrid();
        var producer = new Terminal(192, -1, 1, 1, 63, 0);
        var sink = new Terminal(0, 1, -1, 0, 0, 0);
        var nodes = new LinkedHashMap<Point, EnergyNode>();
        nodes.put(p(0, 0), producer);
        nodes.put(p(0, 4), producer);
        nodes.put(p(1, 0), COPPER);
        nodes.put(p(1, 4), COPPER);
        nodes.put(p(2, 0), sink);
        nodes.put(p(2, 4), sink);
        var closed = new EnergyGrid.Access(0, 0);
        var top = new EnergyGrid.Context(Map.of(p(0, 4), closed), null, null);
        var bottom = new EnergyGrid.Context(Map.of(p(0, 0), closed), null, null);
        var neither = new EnergyGrid.Context(Map.of(p(0, 0), closed, p(2, 4), closed), null, null);
        var first = grid.tick(nodes, 0, true, true, Set.of(), top);
        assertEquals(32, first.stats(p(1, 0)).energyIn());
        assertEquals(NodeStats.IDLE, first.stats(p(1, 4)));
        var second = grid.tick(nodes, 1, true, true, Set.of(), bottom);
        assertEquals(32, second.stats(p(1, 4)).energyIn());
        assertEquals(NodeStats.IDLE, second.stats(p(1, 0)));
        assertEquals(0, grid.tick(nodes, 2, true, true, Set.of(), neither).delivered);
        assertEquals(32, grid.tick(nodes, 3, true, true).delivered);
        assertEquals(96, producer.sent);
        assertEquals(96, sink.got);
    }

    @Test void compareFiveThousandMutationTicksWithColdRoutingAndCheckEveryBalance() {
        Random r = new Random(80808);
        var grid = new EnergyGrid();
        var layout = new LinkedHashMap<Point, EnergyNode>();
        for (int x = 1; x <= 3; x++) for (int z = 0; z < 10; z++) layout.put(p(x, z), COPPER);
        int[] faces = {63, 0, 53, 14, 15, 32, 0, 0, 63, 31};
        int[] in = {-1, 1, 1, 2, 2, 3, 1, 4, -1, 3};
        int[] out = {1, -1, 2, 2, 1, 2, -1, -1, 4, 1};
        boolean[] aliases = new boolean[10];
        for (int tick = 0; tick < 5000; tick++) {
            int z = r.nextInt(10);
            Point point = p(1 + r.nextInt(3), z);
            switch (r.nextInt(12)) {
                case 0 -> layout.remove(point);
                case 1 -> layout.put(point, IRON);
                case 2 -> layout.put(point, COPPER.recolor(r.nextBoolean() ? Paint.BLUE : Paint.RED));
                case 3 -> layout.put(point, COPPER);
                case 4 -> faces[z] = r.nextInt(64);
                case 5 -> in[z] = r.nextInt(6) - 1;
                case 6 -> out[z] = r.nextInt(6) - 1;
                case 7 -> aliases[z] = !aliases[z];
                case 8 -> layout.put(point, new Cable(Cable.Material.DETECTOR, 0));
                default -> { /* change only the dynamic energy budget */ }
            }
            var live = new LinkedHashMap<>(layout);
            var cold = new LinkedHashMap<>(layout);
            var active = new Terminal[10];
            var fresh = new Terminal[10];
            for (int i = 0; i < active.length; i++) {
                active[i] = new Terminal(r.nextInt(5001), in[i], out[i], r.nextInt(5), faces[i], r.nextInt(1000));
                fresh[i] = active[i].copy();
                live.put(p(0, i), active[i]);
                cold.put(p(0, i), fresh[i]);
                if (aliases[i]) {
                    live.put(p(4, i), active[i]);
                    cold.put(p(4, i), fresh[i]);
                }
            }
            boolean roundDown = r.nextBoolean();
            var report = grid.tick(live, tick, roundDown, true);
            var check = new EnergyGrid().tick(cold, tick, roundDown, true);
            assertEquals(check.melted, report.melted);
            assertEquals(check.overloaded, report.overloaded);
            assertEquals(check.conducted, report.conducted);
            assertEquals(check.exposures, report.exposures);
            assertEquals(check.lost, report.lost);
            assertEquals(check.delivered, report.delivered);
            int spent = 0, received = 0;
            for (int i = 0; i < active.length; i++) {
                var source = active[i];
                int limit = source.out < 0 ? 0 : Math.min(source.before, source.count * EnergyNode.packetSize(source.out));
                assertTrue(source.sent <= limit && source.got <= 5000 - source.before);
                assertEquals(source.before + source.got - source.sent, source.eu);
                assertEquals(fresh[i].eu, source.eu);
                assertEquals(fresh[i].loss.milliEu(), source.loss.milliEu());
                var stats = report.stats(p(0, i));
                assertEquals(check.stats(p(0, i)), stats);
                assertTrue(stats.energyIn() <= 5000 - source.before && stats.energyOut() <= limit);
                spent += source.sent;
                received += source.got;
            }
            assertEquals(received, report.delivered);
            assertEquals(spent, report.delivered + report.lost);
        }
    }
}
