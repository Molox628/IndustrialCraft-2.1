package ic2.port.reactor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.HashSet;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import static org.junit.jupiter.api.Assertions.*;
import static ic2.port.reactor.ReactorPart.*;

final class ReactorTest {
    private static List<String> table(String file) throws IOException {
        return Files.readAllLines(Path.of(System.getProperty("ic2.reference"), file));
    }

    private static Reactor layout(String[] grid) {
        Reactor r = new Reactor(3, 0);
        for (int i = 0; i < grid.length; i++) {
            if (!grid[i].equals("-")) r.set(i % 3, i / 3, new Reactor.Cell(byId(grid[i])));
        }
        return r;
    }

    private static String wear(Reactor r, int count) {
        var cells = new ArrayList<String>();
        for (int i = 0; i < count; i++) {
            var c = r.get(i % 3, i / 3);
            cells.add(c == null ? "-" : Integer.toString(c.damage()));
        }
        return String.join(",", cells);
    }

    @TestFactory List<DynamicTest> originalTraces() throws IOException {
        var rows = table("reactor-trace.tsv");
        assertEquals("case\tcycle\tperiod\tenabled\tEU/t\thullHeat\tlayout\twear", rows.removeFirst());
        assertEquals(216, rows.size());
        Set<String> seen = new HashSet<>();
        List<DynamicTest> tests = new ArrayList<>();
        for (int offset = 0; offset < rows.size(); offset += 24) {
            String[] first = rows.get(offset).split("\t");
            assertTrue(seen.add(first[0]));
            String[] grid = first[6].split(",");
            Reactor r = layout(grid);
            for (int cycle = 1; cycle <= 24; cycle++) {
                String[] f = rows.get(offset + cycle - 1).split("\t");
                assertEquals(8, f.length);
                assertEquals(first[0], f[0]);
                assertEquals(Integer.toString(cycle), f[1]);
                assertEquals(first[6], f[6]);
                boolean enabled = cycle <= 8 || (cycle >= 13 && cycle <= 20);
                assertEquals(Boolean.toString(enabled), f[3]);
                var result = r.cycle(enabled);
                String actual = wear(r, grid.length);
                tests.add(DynamicTest.dynamicTest(f[0] + " cycle " + cycle, () -> assertAll(
                        () -> assertEquals(Integer.parseInt(f[2]), Reactor.PERIOD),
                        () -> assertEquals(Float.parseFloat(f[4]), result.euPerTick()),
                        () -> assertEquals(Integer.parseInt(f[5]), result.heat()),
                        () -> assertEquals(f[7], actual))));
            }
        }
        assertEquals(Set.of("vertical", "rowBoundary", "splitThreeWays", "cross", "hullCooling",
                "componentCooling", "exchange", "coupled", "burnout"), seen);
        return tests;
    }

    @TestFactory List<DynamicTest> firstPass() throws IOException {
        var rows = table("reactor.tsv");
        assertEquals("case\tperiod\tEU/t\thullHeat\tcomponents...", rows.removeFirst());
        assertEquals(11, rows.size());
        var result = new ArrayList<DynamicTest>();
        for (String row : rows) {
            String[] f = row.split("\t");
            result.add(DynamicTest.dynamicTest(f[0], () -> {
                var r = new Reactor(3, 0);
                for (int i = 4; i < f.length; i++)
                    r.set((i - 4) % 3, (i - 4) / 3, new Reactor.Cell(byId(f[i].split("=")[0])));
                var run = r.cycle(true);
                assertEquals(Integer.parseInt(f[1]), Reactor.PERIOD);
                assertEquals(Float.parseFloat(f[2]), run.euPerTick());
                assertEquals(Integer.parseInt(f[3]), run.heat());
                for (int i = 4; i < f.length; i++) {
                    var c = r.get((i - 4) % 3, (i - 4) / 3);
                    assertEquals(f[i], c.part().id() + "=" + c.damage());
                }
            }));
        }
        return result;
    }

    @Test void rodsBecomeProductsAtTheLastCycle() {
        for (var part : ReactorPart.values()) {
            if (part.kind != Kind.URANIUM && part.kind != Kind.MOX) continue;
            var r = new Reactor(9, 0);
            r.set(8, 5, new Reactor.Cell(part, part.capacity - 1));
            assertEquals(0, r.cycle(false).euPerTick());
            assertEquals(part, r.get(8, 5).part());
            assertTrue(r.cycle(true).euPerTick() > 0);
            assertEquals(new Reactor.Cell(part.product()), r.get(8, 5));
            assertEquals(0, r.cycle(true).euPerTick());
        }
    }

    @Test void reflectorsAndBreedersRespondToEachCell() {
        Reactor r = new Reactor(4, 6000);
        r.set(0, 0, new Reactor.Cell(NEUTRON_REFLECTOR));
        r.set(1, 0, new Reactor.Cell(DUAL_URANIUM_FUEL_ROD));
        r.set(2, 0, new Reactor.Cell(IRIDIUM_REFLECTOR));
        r.set(1, 1, new Reactor.Cell(LITHIUM_FUEL_ROD));
        assertEquals(40, r.cycle(true).euPerTick());
        assertEquals(2, r.get(0, 0).damage());
        assertEquals(0, r.get(2, 0).damage());
        assertEquals(4, r.get(1, 1).damage());
        r.set(0, 0, new Reactor.Cell(THICK_NEUTRON_REFLECTOR, 119999));
        r.set(1, 1, new Reactor.Cell(LITHIUM_FUEL_ROD, 9999));
        r.set(2, 0, new Reactor.Cell(DEPLETED_ISOTOPE_FUEL_ROD, 9999));
        r.cycle(true);
        assertNull(r.get(0, 0));
        assertEquals(TRITIUM_FUEL_ROD, r.get(1, 1).part());
        assertEquals(RE_ENRICHED_URANIUM, r.get(2, 0).part());
    }

    @Test void packPlatingAndCondensator() {
        Reactor r = new Reactor(4, 0);
        r.set(0, 0, new Reactor.Cell(HEATPACK));
        r.set(1, 0, new Reactor.Cell(RSH_CONDENSATOR, 19999));
        r.set(2, 0, new Reactor.Cell(COMPONENT_HEAT_VENT));
        r.set(0, 1, new Reactor.Cell(HEX_HEAT_STORAGE));
        r.set(0, 2, new Reactor.Cell(PLATING));
        r.set(1, 2, new Reactor.Cell(HEAT_PLATING));
        r.set(2, 2, new Reactor.Cell(CONTAINMENT_PLATING));
        var result = r.cycle(false);
        assertEquals(13500, result.maxHeat());
        assertEquals(.95f * .99f * .9f, result.heatEffect());
        assertEquals(20000, r.get(1, 0).damage());
        assertEquals(1, r.get(0, 1).damage());
        assertEquals(0, result.emittedHeat());
    }

    @Test void fluidModeUsesCoolantAndReturnsUnventedHeat() {
        Reactor r = new Reactor(9, 0);
        r.set(0, 0, new Reactor.Cell(URANIUM_FUEL_ROD));
        r.set(1, 0, new Reactor.Cell(HEAT_VENT));
        var full = r.cycle(true, true, 10000);
        assertEquals(0, full.euPerTick());
        assertEquals(8, full.coolantUsed());
        assertEquals(0, full.heat());
        assertEquals(2, r.cycle(true, true, 4).heat());
        assertEquals(6, r.cycle(true, true, 0).heat());
        r = new Reactor(9, 5001);
        r.set(0, 0, new Reactor.Cell(MOX_FUEL_ROD));
        assertEquals(5009, r.cycle(true, true, 10000).heat());
        assertTrue(r.cycle(true).euPerTick() > 15);
    }

    @Test void safetyLimitsAndCoordinates() {
        Reactor r = new Reactor(3, 9996);
        r.set(0, 0, new Reactor.Cell(URANIUM_FUEL_ROD));
        assertTrue(r.cycle(true).overheated());
        assertNull(r.get(-1, 0));
        assertNull(r.get(3, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> r.set(3, 0, null));
        assertThrows(IllegalArgumentException.class, () -> new Reactor.Cell(HEAT_STORAGE, 10001));
        assertThrows(IllegalArgumentException.class, () -> new Reactor(10, 0));
    }

    @Test void simulatedPumpingAndHeatExchangeConserveCoolant() {
        var core = new CoolantCircuit(true);
        var exchanger = new CoolantCircuit(false);
        assertEquals(0, core.fill(CoolantCircuit.HOT, 5, false));
        assertEquals(10000, core.fill(CoolantCircuit.COLD, Long.MAX_VALUE, true));
        assertEquals(0, core.input());
        core.fill(CoolantCircuit.COLD, 5000, false);
        core.convert(3200);
        var amount = exchanger.fill(core.fluidId(), core.drain(CoolantCircuit.HOT, 3200, true), true);
        assertEquals(2000, amount);
        assertEquals(3200, core.output());
        assertEquals(amount, exchanger.fill(core.fluidId(), core.drain(CoolantCircuit.HOT, amount, false), false));
        exchanger.convert(amount);
        assertEquals(0, exchanger.transferable());
        assertEquals(amount, core.fill(exchanger.fluidId(), exchanger.drain(CoolantCircuit.COLD, amount, false), false));
        assertEquals(3800, core.input());
        assertEquals(1200, core.output());
        assertEquals("", exchanger.fluidId());
        assertThrows(IllegalArgumentException.class, () -> core.convert(3801));
    }

    @Test void fluidVesselRunsGeigerWithoutExportingElectricity() {
        var r = new Reactor(9, 0);
        r.set(0, 0, new Reactor.Cell(URANIUM_FUEL_ROD));
        var dry = r.cycle(true, true, 0);
        assertEquals(5, dry.rawEuPerTick());
        assertEquals(0, dry.euPerTick());
        assertEquals(0, dry.coolantUsed());
        assertTrue(dry.active());
        r.set(1, 0, new Reactor.Cell(REACTOR_HEAT_VENT));
        var idle = r.cycle(false, true, 1000);
        assertTrue(idle.coolantUsed() > 0);
        assertFalse(idle.active());
        assertTrue(new Reactor(3, 1000).cycle(false).active());
        assertFalse(new Reactor(3, 999).cycle(false).active());
    }

    @Test void containmentAndPlatingAffectBothHullAndExplosion() {
        var r = new Reactor(9, 11499);
        r.set(0, 0, new Reactor.Cell(PLATING));
        r.set(1, 0, new Reactor.Cell(CONTAINMENT_PLATING));
        r.set(2, 0, new Reactor.Cell(QUAD_MOX_FUEL_ROD));
        r.set(3, 0, new Reactor.Cell(IRIDIUM_REFLECTOR));
        var safe = r.cycle(false);
        assertEquals(11500, safe.maxHeat());
        assertFalse(safe.overheated());
        assertEquals(17 * ((.95f * .90f) * (.95f * .90f)), safe.explosionPower());
        assertTrue(r.cycle(true).overheated());
    }
}
