package ic2.port.energy;

import ic2.api.energy.EnergyNode;
import ic2.api.energy.Side;
import ic2.port.energy.EnergyGrid.Point;
import java.util.HashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

import static ic2.port.energy.Paint.*;
import static org.junit.jupiter.api.Assertions.*;

class PaintTest {
    @Test void onlyGlassAndInsulatedConductorsAcceptPaint() {
        int paintable = 0;
        for (Cable cable : Cable.TYPES.values()) {
            boolean allowed = cable.id().contains("insulated_") || cable.id().equals("glass_cable");
            assertEquals(allowed, cable.paintable(), cable.id());
            assertSame(cable, cable.recolor(BLACK));
            if (allowed) {
                paintable++;
                Cable red = cable.recolor(RED);
                assertEquals(RED, red.color());
                assertSame(red, red.recolor(RED));
                assertEquals(cable, red.recolor(BLACK));
                assertEquals(cable.id(), red.id());
            } else {
                assertSame(cable, cable.recolor(RED));
                assertThrows(IllegalArgumentException.class, () -> new Cable(cable.material(), 0, RED));
            }
        }
        assertEquals(8, paintable);
    }

    @Test void strippingLastInsulationClearsPaint() {
        Cable gold = Cable.TYPES.get("insulated_gold_cable").recolor(CYAN);
        assertEquals(CYAN, gold.withInsulation(2).color());
        assertEquals(gold, gold.withInsulation(2).withInsulation(1));
        assertEquals(BLACK, gold.withInsulation(0).withInsulation(1).color());
    }

    @Test void allColorPairsUseTheSameRuleForRoutingAndDisplay() {
        assertEquals(16, Paint.values().length);
        var grid = new EnergyGrid();
        var nodes = new HashMap<Point, EnergyNode>();
        var source = new PowerUnit(PowerUnit.Kind.CESU);
        var sink = new PowerUnit(PowerUnit.Kind.CESU);
        source.configure(Side.EAST, false);
        nodes.put(new Point(0, 0, 0), source);
        nodes.put(new Point(3, 0, 0), sink);
        for (Paint a : Paint.values()) for (Paint b : Paint.values()) {
            boolean connected = a == BLACK || b == BLACK || a == b;
            assertEquals(connected, a.connects(b));
            nodes.put(new Point(1, 0, 0), Cable.TYPES.get("insulated_copper_cable").recolor(a));
            nodes.put(new Point(2, 0, 0), Cable.TYPES.get("glass_cable").recolor(b));
            source.restore(128, 0);
            sink.restore(0, 0);
            grid.tick(nodes, 0, true, true);
            assertEquals(connected ? 128 : 0, sink.energy(), a + " -> " + b);
            assertEquals(128, source.energy() + sink.energy());
        }
    }

    @Test void blockedShortestPathCanDetourThroughNeutralConductors() {
        var grid = new EnergyGrid();
        var nodes = new HashMap<Point, EnergyNode>();
        var source = new PowerUnit(PowerUnit.Kind.CESU);
        var sink = new PowerUnit(PowerUnit.Kind.CESU);
        source.configure(Side.EAST, false);
        source.restore(256, 0);
        nodes.put(new Point(0, 0, 0), source);
        nodes.put(new Point(1, 0, 0), Cable.TYPES.get("glass_cable").recolor(BLUE));
        nodes.put(new Point(2, 0, 0), Cable.TYPES.get("glass_cable").recolor(ORANGE));
        nodes.put(new Point(3, 0, 0), sink);
        nodes.put(new Point(1, 1, 0), Cable.TYPES.get("iron_cable"));
        nodes.put(new Point(2, 1, 0), Cable.TYPES.get("iron_cable"));
        var report = grid.tick(nodes, 0, true, true);
        assertEquals(127, report.delivered);
        assertEquals(1, report.lost);
        nodes.remove(new Point(2, 1, 0));
        assertEquals(0, grid.tick(nodes, 1, true, true).delivered);
        assertEquals(128, source.energy());
    }

    @Test void rollerConsumesDyeOnlyOnTheThirtySecondUseWithRefillEnabled() {
        var attempts = new AtomicInteger();
        int damage = 0;
        for (int i = 1; i <= 31; i++) {
            damage = Paint.afterUse(damage, true, () -> attempts.incrementAndGet() == 1);
            assertEquals(i, damage);
        }
        assertEquals(-1, Paint.afterUse(damage, false, () -> fail("refill is off")));
        assertEquals(0, attempts.get());
        assertEquals(0, Paint.afterUse(damage, true, () -> attempts.incrementAndGet() == 1));
        assertEquals(-1, Paint.afterUse(damage, true, () -> attempts.incrementAndGet() == 1));
        assertEquals(2, attempts.get());
    }
}
