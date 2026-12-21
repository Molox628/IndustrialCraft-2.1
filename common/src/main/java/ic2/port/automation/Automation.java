package ic2.port.automation;

import ic2.api.transport.FluidPort;
import ic2.port.transport.Reservoir;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public enum Automation {
    BATCH_CRAFTER(20000, 1, 5, 0),
    SORTING_MACHINE(15000, 2, 7, 0),
    FLUID_REGULATOR(10000, 4, 1, 10000),
    FLUID_DISTRIBUTOR(0, -1, 1, 1000),
    WEIGHTED_ITEM_DISTRIBUTOR(0, -1, 1, 0),
    WEIGHTED_FLUID_DISTRIBUTOR(0, -1, 1, 1000);

    public final int capacity, tier, rows, tank;
    Automation(int capacity, int tier, int rows, int tank) {
        this.capacity = capacity;
        this.tier = tier;
        this.rows = rows;
        this.tank = tank;
    }

    public static final int SORT_COST = 20, TRANSFER_COST = 10, CRAFT_COST = 2, CRAFT_TICKS = 40;

    public boolean weighted() { return this == WEIGHTED_FLUID_DISTRIBUTOR || this == WEIGHTED_ITEM_DISTRIBUTOR; }
    public int battery() {
        return switch (this) {
            case BATCH_CRAFTER -> 35;
            case SORTING_MACHINE -> 53;
            case FLUID_REGULATOR -> 8;
            default -> -1;
        };
    }
    public int sampleCount() { return this == BATCH_CRAFTER ? 9 : this == SORTING_MACHINE ? 42 : 0; }

    public boolean acceptsFluid(int side, int facing, boolean mode) {
        if (side < 0 || side > 5 || facing < 0 || facing > 5) return false;
        return switch (this) {
            case FLUID_DISTRIBUTOR -> (side == facing) != mode;
            case WEIGHTED_FLUID_DISTRIBUTOR -> side == facing;
            case FLUID_REGULATOR -> side != facing;
            default -> false;
        };
    }

    /** InvSlotUpgrade rounding. Each operation consumes a real ingredient from a stack of at most 64. */
    public record Rates(int tier, int capacity, int duration, int cost, int operations) {
        public int rescale(int progress, int oldDuration) {
            return Math.clamp((int)Math.floor((double)progress * duration / oldDuration + 0.1),0,duration-1);
        }
    }

    public Rates rates(int speed, int transformers, int storage) {
        if (speed < 0 || transformers < 0 || storage < 0) throw new IllegalArgumentException("Negative upgrades");
        if (this != BATCH_CRAFTER)
            return new Rates(this == SORTING_MACHINE ? tier + transformers : tier, capacity,1,0,1);
        double length = CRAFT_TICKS * Math.pow(.7,speed);
        int operations = Math.min(64,(int)Math.ceil(1.0 / length));
        int duration = Math.max(1,(int)Math.round(length * operations));
        int cost = (int)Math.min(Integer.MAX_VALUE,Math.round(CRAFT_COST * Math.pow(1.6,speed)));
        int size = (int)Math.min(Integer.MAX_VALUE,capacity + 10_000L * storage + (long)duration * cost);
        return new Rates(tier + transformers,size,duration,cost,operations);
    }

    /** Only a validated click from the open menu can change the priority matrix. */
    public static final class Priority {
        private final List<Integer> order = new ArrayList<>();
        public int[] order() { return order.stream().mapToInt(Integer::intValue).toArray(); }
        public int get(int row) { return row < 0 || row >= order.size() ? -1 : order.get(row); }
        public boolean contains(int side) { return order.contains(side); }
        public boolean click(int row, int side, int input) {
            if (row < 0 || row >= 5 || side < 0 || side > 5 || input < 0 || input > 5 || side == input)
                return false;
            exclude(input);
            int earlier = order.indexOf(side);
            if (earlier >= 0) order.remove(earlier);
            if (earlier != row) {
                if (row >= order.size()) order.add(side);
                else order.set(row,side);
            }
            return true;
        }
        public void restore(int[] sides) {
            if (sides.length > 5 || Arrays.stream(sides).anyMatch(s -> s < 0 || s > 5)
                    || Arrays.stream(sides).distinct().count() != sides.length)
                throw new IllegalArgumentException("Invalid distributor priorities");
            order.clear();
            for (int side : sides) order.add(side);
        }
        public void exclude(int input) { order.remove(Integer.valueOf(input)); }
        public void toggle(int side, int input) {
            if (side < 0 || side > 5 || input < 0 || input > 5) throw new IllegalArgumentException("Invalid side");
            exclude(input);
            if (side != input && !order.remove(Integer.valueOf(side))) order.add(side);
        }
    }

    /** Reallocate unused shares until every accepting destination is full or the source is empty. */
    public static int distribute(Reservoir from, List<FluidPort> outputs, boolean priority) {
        return distributeTo(from,outputs.stream().map(from::outlet).toList(),priority);
    }

    public static int distributeTo(Reservoir from, List<Reservoir.Outlet> outputs, boolean priority) {
        int before = from.amount();
        if (priority) {
            for (var port : outputs) {
                if (from.amount() == 0) break;
                port.move(from.amount(),false);
            }
            return before - from.amount();
        }
        var accepting = new ArrayList<Reservoir.Outlet>();
        long available = 0;
        for (var port : outputs) {
            int room = port.move(before,true);
            if (room <= 0 || room > before) continue;
            accepting.add(port);
            available += room;
        }
        int remaining = (int)Math.min(available,before);
        while (remaining > 0 && !accepting.isEmpty()) {
            int share = remaining / accepting.size();
            int last = remaining;
            var iterator = accepting.iterator();
            while (iterator.hasNext() && remaining > 0) {
                // When division rounds down to zero IC2 gives the remainder to the first accepting side.
                int moved = iterator.next().move(share == 0 ? remaining : share,false);
                if (moved < share) iterator.remove();
                remaining -= moved;
            }
            if (share == 0 || last == remaining) break;
        }
        return before - from.amount();
    }

    public static int regulate(Reservoir source, FluidPort destination, int amount, int eu, int tick, boolean perTick) {
        return regulate(source.outlet(destination),amount,eu,tick,perTick);
    }

    public static int regulate(Reservoir.Outlet destination, int amount, int eu, int tick, boolean perTick) {
        if (eu < TRANSFER_COST || amount < 1 || amount > 1000 || (!perTick && tick % 20 != 0)) return 0;
        return destination.move(amount,false);
    }

    public static int batch(int requested, int available, int room, int eu) {
        return requested > 0 && requested <= available && requested <= room && requested <= eu / SORT_COST ? requested : 0;
    }
}
