package ic2.port.energy;

import ic2.api.energy.EnergyLoss;
import ic2.api.energy.EnergyNode;
import ic2.api.energy.Side;
import ic2.port.energy.EnergyGrid.Point;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.*;

/** Rows measured with LegacyEnergyProbe against IC2 2.8.222 on Forge 1.12.2. */
class LegacyEnergyTest {
    private static final Point ORIGIN = new Point(0, 0, 0);

    static Stream<Arguments> examples() throws Exception {
        var result = Stream.<Arguments>builder();
        for (boolean floor : List.of(true, false)) {
            Path table = Path.of("tools/legacy/" + (floor ? "energy" : "energy-fractional") + ".tsv");
            if (!Files.isRegularFile(table)) table = Path.of("..").resolve(table);
            var rows = Files.readAllLines(table);
            assertEquals(32, rows.size());
            for (String row : rows.subList(1, rows.size())) {
                String[] fields = row.split("\t", -1);
                assertEquals(24, fields.length);
                result.add(Arguments.of(fields[0], floor, fields));
            }
        }
        return result.build();
    }

    private static class Producer implements EnergyNode, EnergyLoss.Owner {
        final String[] row;
        final EnergyLoss debt = new EnergyLoss();
        int used;
        Producer(String[] row) { this.row = row; }
        @Override public int sourceTier() { return Integer.parseInt(row[4]); }
        @Override public int availableEu() { return Integer.parseInt(row[5]); }
        @Override public int sourcePackets() { return Integer.parseInt(row[6]); }
        @Override public boolean emitsTo(Side side) {
            return Boolean.parseBoolean(row[10]) && side.name().equals(row[22]);
        }
        @Override public EnergyLoss outputLoss() { return debt; }
        @Override public void extractEu(int amount) { used += amount; }
    }

    private static class Receiver implements EnergyNode {
        final String[] row;
        int stored, calls;
        Receiver(String[] row) { this.row = row; }
        @Override public int sinkTier() { return Integer.parseInt(row[7]); }
        @Override public int demandedEu() { return Integer.parseInt(row[8]); }
        @Override public boolean acceptsFrom(Side side) { return side.name().equals(row[23]); }
        @Override public int injectEnergy(Side direction, int amount, int tier, boolean simulate) {
            assertFalse(simulate);
            assertEquals(row[14], direction.name());
            assertEquals(Integer.parseInt(row[15]), tier);
            calls++;
            int accepted = Math.min(amount, Integer.parseInt(row[9]));
            stored += accepted;
            return amount - accepted;
        }
    }

    @ParameterizedTest(name = "{0}, roundEnetLoss={1}")
    @MethodSource("examples")
    void measuredPulse(String name, boolean floor, String[] row) {
        var source = new Producer(row);
        var sink = new Receiver(row);
        var wire = new Cable(Cable.Material.valueOf(row[1].toUpperCase(Locale.ROOT)), Integer.parseInt(row[2]));
        var direction = name.startsWith("axis_") ? Side.valueOf(name.substring(5).toUpperCase(Locale.ROOT)) : Side.EAST;
        var nodes = new LinkedHashMap<Point, EnergyNode>();
        nodes.put(ORIGIN, source);
        Point end = ORIGIN.relative(direction);
        for (int i = 0; i < Integer.parseInt(row[3]); i++) {
            nodes.put(end, wire);
            end = end.relative(direction);
        }
        nodes.put(end, sink);
        var report = new EnergyGrid().tick(nodes, 0, floor, true);
        double drawn = Double.parseDouble(row[11]), received = Double.parseDouble(row[12]);
        // A fresh whole-EU source owes the fractional part of the measured loss.
        assertEquals((int)Math.floor(drawn), source.used);
        assertEquals((int)Math.ceil(received), sink.stored);
        assertEquals(drawn - received, report.lost + source.debt.milliEu() / 1000.0, 1e-8);
        assertEquals(source.used, sink.stored + report.lost);
        assertEquals(Integer.parseInt(row[13]), sink.calls);
        assertEquals(Integer.parseInt(row[16]), report.melted.size());
        assertEquals(Integer.parseInt(row[17]), report.stripped.size());
        var peak = report.overloaded.get(end);
        assertEquals(Integer.parseInt(row[18]), peak == null ? -1 : EnergyNode.voltage(peak));
        assertEquals(Double.parseDouble(row[19]), report.stats(end).getEnergyIn(), 1e-8);
        assertEquals(Double.parseDouble(row[20]), report.stats(ORIGIN).getEnergyOut(), 1e-8);
        assertEquals(Double.parseDouble(row[21]), report.stats(end).getVoltage(), 1e-8);
    }
}
