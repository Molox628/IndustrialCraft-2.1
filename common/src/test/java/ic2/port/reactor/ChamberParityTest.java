package ic2.port.reactor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import static org.junit.jupiter.api.Assertions.*;

final class ChamberParityTest {
    private static Reactor setup(String[] row) {
        Reactor reactor = new Reactor(3, Integer.parseInt(row[1]));
        String[] parts = row[3].split(",");
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].equals("-")) continue;
            String[] part = parts[i].split("@");
            reactor.set(i % 3, i / 3, new Reactor.Cell(ReactorPart.byId(part[0]),
                    part.length == 2 ? Integer.parseInt(part[1]) : 0));
        }
        return reactor;
    }

    private static String stacks(Reactor reactor, int count) {
        List<String> slots = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Reactor.Cell c = reactor.get(i % 3, i / 3);
            slots.add(c == null ? "-" : c.part().id() + "@" + c.damage());
        }
        return String.join(",", slots);
    }

    @TestFactory List<DynamicTest> chamberObservations() throws IOException {
        Path path = Path.of("tools/legacy/chambers.tsv");
        if (!Files.isRegularFile(path)) path = Path.of("..").resolve(path);
        Map<String,List<String[]>> groups = new LinkedHashMap<>();
        List<String> rows = Files.readAllLines(path);
        assertEquals(266, rows.size());
        for (String row : rows.subList(1, rows.size())) {
            String[] columns = row.split("\t");
            assertEquals(13, columns.length);
            groups.computeIfAbsent(columns[0], key -> new ArrayList<>()).add(columns);
        }
        assertEquals(47, groups.size());
        assertEquals(45, rows.stream().filter(s -> s.startsWith("threshold") && s.contains(",-,")).count());
        List<DynamicTest> tests = new ArrayList<>();
        groups.forEach((name, series) -> {
            Reactor r = setup(series.getFirst());
            int index = 0;
            double total = 0;
            long heat = 0;
            for (String[] row : series) {
                int target = Integer.parseInt(row[4]);
                assertTrue(index < target);
                boolean fluid = Boolean.parseBoolean(row[2]);
                Reactor.Result result;
                do {
                    result = r.cycle(true, fluid, 10000);
                    total += result.rawOutput();
                    heat += result.emittedHeat();
                    index++;
                } while (index < target);
                String expected = String.join("\t", java.util.Arrays.copyOfRange(row, 5, 13));
                // IC2 2.8.222-ex112 names the tritium product but does not register it.
                // Preserve the completed rod in the port instead of losing an item.
                if (name.startsWith("threshold") && row[12].contains(",-,"))
                    expected = expected.replace(",-,", ",tritium_fuel_rod@0,");
                final String fixture = expected;
                String actual = result.rawOutput() + "\t" + result.heat() + "\t" + result.maxHeat()
                        + "\t" + result.heatEffect() + "\t" + result.emittedHeat() + "\t" + total + "\t"
                        + heat + "\t" + stacks(r, row[3].split(",").length);
                tests.add(DynamicTest.dynamicTest(name + " cycle " + target, () -> assertEquals(fixture, actual)));
            }
        });
        return tests;
    }
}
