import ic2.api.energy.EnergyNode;
import ic2.port.energy.Cable;
import ic2.port.energy.EnergyGrid;
import ic2.port.energy.EnergyGrid.Point;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;

/**
 * JDK 25 standalone comparison for 26.4.7 and 26.4.8. No game or loader required.
 * java -Xms512m -Xmx512m -cp build/libs/ic2-26.4-fabric.jar tools/EnergyBenchmark.java
 */
public final class EnergyBenchmark {
    private static final int PULSE = 8192;
    private static final Cable GLASS = new Cable(Cable.Material.GLASS, 0);
    private static final Cable GATE = new Cable(Cable.Material.SPLITTER, 0);
    private static final com.sun.management.ThreadMXBean MEMORY =
            ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean
                    && bean.isThreadAllocatedMemorySupported() && bean.isThreadAllocatedMemoryEnabled() ? bean : null;

    private static final class Supply implements EnergyNode {
        long out;
        @Override public int sourceTier() { return 5; }
        @Override public int availableEu() { return PULSE; }
        @Override public void extractEu(int eu) { out += eu; }
    }

    private static final class Load implements EnergyNode {
        long in;
        @Override public int sinkTier() { return 5; }
        @Override public int demandedEu() { return 1_000_000; }
        @Override public void insertEu(int eu) { in += eu; }
    }

    private enum Scenario { STABLE, REMOTE, LOCAL }

    private static void measure(int width, int depth, int count, Scenario scenario, int samples) {
        var nodes = new LinkedHashMap<Point, EnergyNode>();
        var grid = new EnergyGrid();
        for (int i = 0; i < count; i++) nodes.put(new Point(-1, 0, i * depth / count), new Supply());
        for (int x = 0; x < width; x++) for (int z = 0; z < depth; z++) nodes.put(new Point(x, 0, z), GLASS);
        for (int i = 0; i < count; i++) nodes.put(new Point(width, 0, i * depth / count), new Load());
        Point gate = switch (scenario) {
            case STABLE -> null;
            case REMOTE -> new Point(width + 10, 0, 0);
            case LOCAL -> new Point(width / 2, 0, depth / 2);
        };
        int warmup = Math.max(24, samples / 2);
        long[] times = new long[samples];
        long before = 0, delivered = 0, lost = 0;
        for (int i = -warmup; i < samples; i++) {
            if (i == 0 && MEMORY != null) before = MEMORY.getCurrentThreadAllocatedBytes();
            long start = System.nanoTime();
            if (gate != null) {
                if ((i & 1) == 0) nodes.put(gate, GATE);
                else nodes.remove(gate);
            }
            var report = grid.tick(nodes, i + warmup, true, true);
            if (i >= 0) times[i] = System.nanoTime() - start;
            if (report.delivered + report.lost != (long)PULSE * count || report.delivered <= 0
                    || !report.melted.isEmpty() || !report.overloaded.isEmpty())
                throw new AssertionError("Packet accounting or overload changed");
            delivered += report.delivered;
            lost += report.lost;
        }
        long allocated = MEMORY == null ? -1 : (MEMORY.getCurrentThreadAllocatedBytes() - before) / samples;
        long in = 0, out = 0;
        for (var node : nodes.values()) {
            if (node instanceof Supply supply) out += supply.out;
            if (node instanceof Load load) in += load.in;
        }
        if (in != delivered || out != delivered + lost) throw new AssertionError("Energy mismatch");
        Arrays.sort(times);
        System.out.printf(Locale.ROOT, "%dx%d\t%d\t%s\t%d\t%.4f\t%.4f\t%d%n", width, depth, count, scenario,
                samples, times[samples / 2] / 1e6, times[(samples * 95 - 1) / 100] / 1e6, allocated);
    }

    public static void main(String[] args) {
        System.out.println("grid\tsources\tcase\tn\tmedian_ms\tp95_ms\tbytes_per_tick");
        measure(16, 16, 8, Scenario.STABLE, 160); // Additional JIT warmup.
        measure(32, 1, 1, Scenario.STABLE, 1000);
        measure(256, 1, 1, Scenario.STABLE, 500);
        measure(32, 32, 8, Scenario.STABLE, 160);
        measure(32, 32, 32, Scenario.STABLE, 80);
        measure(64, 64, 16, Scenario.STABLE, 60);
        measure(32, 32, 8, Scenario.REMOTE, 160);
        measure(32, 32, 8, Scenario.LOCAL, 160);
    }
}
