package ic2.port.mining;

import java.util.HashSet;

/** PumpUtil.searchFluidSource in relative coordinates. Positive height points upstream.
 * Inspection must never modify flowing blocks, including when there is no source. */
final class PumpSearch {
    record Point(int x, int height, int z) {
        Point move(int dx, int dy, int dz) { return new Point(x + dx, height + dy, z + dz); }
    }
    /** -1 outside this liquid, zero at a source, increasing values farther downstream. */
    @FunctionalInterface interface Decay { int at(Point point); }

    // Preserve the legacy tie breaks. In particular the sideways search starts to the west.
    private static final int[][] UP = {{0,0}, {1,0}, {-1,0}, {0,1}, {0,-1}};
    private static final int[][] SIDES = {{-1,0}, {0,1}, {0,-1}, {1,0}};

    static Point source(Decay level) {
        Point pos = new Point(0,0,0);
        int decay = level.at(pos);
        if (decay < 0) return null;
        climb: for (int i = 0; i < 64; i++) {
            for (int[] step : UP) {
                var next = pos.move(step[0], 1, step[1]);
                int value = level.at(next);
                if (value < 0) continue;
                pos = next;
                decay = value;
                continue climb;
            }
            for (int[] step : SIDES) {
                var next = pos.move(step[0], 0, step[1]);
                int value = level.at(next);
                if (value < 0 || value >= decay) continue;
                pos = next;
                decay = value;
                continue climb;
            }
            break;
        }

        // Remember a source already found when an outward current extends beyond the final 5x5.
        Point fallback = decay == 0 ? pos : null;
        var seen = new HashSet<Point>();
        follow: for (int i = 0; i < 64; i++) {
            seen.add(pos);
            for (int[] step : SIDES) {
                var next = pos.move(step[0], 0, step[1]);
                if (seen.contains(next)) continue;
                int value = level.at(next);
                if (value < 0) continue;
                if (value == 0) return next;
                pos = next;
                continue follow;
            }
            break;
        }
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            var near = pos.move(x, 0, z);
            if (level.at(near) == 0) return near;
        }
        return fallback;
    }
    private PumpSearch() {}
}
