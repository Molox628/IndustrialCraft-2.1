package ic2.port.mining;

import java.util.ArrayList;
import java.util.List;

/** Whole ticks, EU and relative block coordinates for the two Experimental miners. */
public final class Mining {
    public enum Machine {
        MINER(1000, 3), ADVANCED_MINER(4_000_000, 4), PUMP(40, 1);
        public final int capacity, rows;
        Machine(int capacity, int rows) { this.capacity = capacity; this.rows = rows; }
        public int tier(int configured) {
            int miner = Math.clamp(configured, 1, 5);
            return switch (this) {
                case MINER -> miner;
                case ADVANCED_MINER -> Math.min(5, miner + 2);
                case PUMP -> 1;
            };
        }
    }

    public enum Job {
        NONE(0, 0, 0), AIR(3, 20, 0), WITHDRAW(3, 20, 0),
        DRILL(6, 200, 50), DIAMOND(20, 50, 80), IRIDIUM(200, 20, 800),
        PUMP(1, 20, 0), ADVANCED(0, 20, 0), CUSTOM(0, 0, 0);

        public final int rate, ticks, tool;
        Job(int rate, int ticks, int tool) {
            this.rate = rate;
            this.ticks = ticks;
            this.tool = tool;
        }
        public int lift(int depth) {
            if (depth < 0) throw new IllegalArgumentException("Negative depth");
            return tool > 0 || this == CUSTOM ? Math.multiplyExact(2, depth) : 0;
        }
        public static Job drill(String item) {
            return switch (item) {
                case "ic2:drill" -> DRILL;
                case "ic2:diamond_drill" -> DIAMOND;
                case "ic2:iridium_drill" -> IRIDIUM;
                default -> NONE;
            };
        }
    }

    public enum Scanner {
        NONE(0, 0, 0), OD(3, 16, 50), OV(6, 32, 250);
        public final int radius, advancedRadius, layerCost;
        Scanner(int radius, int advancedRadius, int layerCost) {
            this.radius = radius;
            this.advancedRadius = advancedRadius;
            this.layerCost = layerCost;
        }
        public static Scanner from(String item) {
            return switch (item) {
                case "ic2:scanner" -> OD;
                case "ic2:advanced_scanner" -> OV;
                default -> NONE;
            };
        }

        /** Linear cursor, X moves first and the Y coordinate decreases after each square. */
        public Offset at(int cursor) {
            if (cursor < 0 || this == NONE) throw new IllegalArgumentException("Invalid scan cursor");
            int width = 2 * advancedRadius + 1;
            return new Offset(cursor % width - advancedRadius, cursor / (width * width) + 1,
                    cursor / width % width - advancedRadius);
        }
    }

    public record Offset(int x, int depth, int z) {}

    /** One axis per step. Solid blocks between the pipe and the ore must be removed first. */
    public static List<Offset> approach(int x, int depth, int z) {
        if (x < -6 || x > 6 || z < -6 || z > 6 || depth <= 0)
            throw new IllegalArgumentException("Outside scanner range");
        int dx = Math.abs(x), dz = -Math.abs(z);
        int error = dx + dz, cx = 0, cz = 0;
        var path = new ArrayList<Offset>();
        while (cx != x || cz != z) {
            if (2 * error > dz) {
                error += dz;
                cx += Integer.signum(x);
            } else {
                error += dx;
                cz += Integer.signum(z);
            }
            path.add(new Offset(cx, depth, cz));
        }
        return path;
    }

    /** Retain an add-on drill's quoted work across reloads, but never across tool or rate changes. */
    public record DrillCycle(String item, int rate, int ticks) {
        public DrillCycle {
            if (item == null || item.isEmpty() || rate < 0 || ticks < 0)
                throw new IllegalArgumentException("Invalid drill cycle");
        }
    }

    /** A paid operation may wait for tool charge or depth EU without paying the work cost again. */
    public static final class Work {
        private Job job = Job.NONE;
        private int progress;
        private DrillCycle custom;
        public DrillCycle custom() { return custom; }
        public int rate() { return custom == null ? job.rate : custom.rate(); }
        public int ticks() { return custom == null ? job.ticks : custom.ticks(); }
        public Job job() { return job; }
        public int progress() { return progress; }
        public void restore(Job job, int progress) { restore(job, progress, null); }
        public void restore(Job job, int progress, DrillCycle custom) {
            if ((job == Job.CUSTOM) != (custom != null) || progress < 0
                    || progress > (custom == null ? job.ticks : custom.ticks()))
                throw new IllegalArgumentException("Invalid mining progress");
            this.job = job;
            this.custom = custom;
            this.progress = progress;
        }
        public void select(Job next) { if (job != next) restore(next, 0); }
        public boolean ready() { return job != Job.NONE && progress == ticks(); }
        public boolean advance(int eu) { return advance(eu, rate(), ticks()); }
        public boolean advance(int eu, int demand, int duration) {
            if (job == Job.NONE || progress >= duration || eu < demand) return false;
            progress++;
            return true;
        }
        public void clear() { restore(Job.NONE, 0); }
    }

    private Mining() {}
}
