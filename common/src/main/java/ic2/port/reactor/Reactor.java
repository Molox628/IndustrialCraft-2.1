package ic2.port.reactor;

import java.util.Objects;
import static ic2.port.reactor.ReactorPart.*;
import static ic2.port.reactor.ReactorPart.Kind.*;

/**
 * A stand-alone IC2 reactor. One call to cycle corresponds to one processChambers invocation.
 * Empty positions are null. Coordinates count from the top left. The host owns the 20-tick clock,
 * coolant tanks, redstone, EU transfer and world effects. Persist hull heat and every occupied cell.
 */
public final class Reactor {
    public static final int PERIOD = 20, ROWS = 6, BASE_HEAT = 10000;
    public record Cell(ReactorPart part, int damage) {
        public Cell {
            Objects.requireNonNull(part);
            if (damage < 0 || damage > part.capacity) throw new IllegalArgumentException("Invalid " + part + " wear " + damage);
        }
        public Cell(ReactorPart part) { this(part, 0); }

        boolean acceptsHeat() {
            return part.storesHeat() && (part.kind != CONDENSATOR || damage < part.capacity);
        }

        int thermalReading() {
            // IC2 condensators accumulate damage but inherit the default getCurrentHeat() reading.
            return part.kind == CONDENSATOR ? 0 : damage;
        }
    }

    public record Result(int heat, int maxHeat, float euPerTick, int emittedHeat, int coolantUsed,
                         float heatEffect, float explosionPower, float rawOutput) {
        public boolean overheated() { return heat >= maxHeat; }
        // Output drives the reactor and Geiger sounds even when the coolant vessel disconnects EU.
        public float rawEuPerTick() { return rawOutput * 5; }
        public boolean active() { return heat >= 1000 || rawOutput > 0; }
    }

    private final int columns;
    private final Cell[] grid;
    private final int[][] neighbours;
    private int heat, limit, emitted;
    private float output, heatEffect;
    private boolean fluid;

    public Reactor(int columns, int heat) {
        if (columns < 3 || columns > 9 || heat < 0) throw new IllegalArgumentException("Invalid IC2 chamber");
        this.columns = columns;
        this.heat = heat;
        grid = new Cell[ROWS * columns];
        neighbours = new int[grid.length][];
        for (int i = 0; i < grid.length; i++) {
            int x = i % columns, y = i / columns;
            // Pulse and heat sharing order matters when a part breaks or there is a remainder.
            neighbours[i] = new int[] {index(x - 1, y), index(x + 1, y), index(x, y - 1), index(x, y + 1)};
        }
    }

    private int index(int x, int y) {
        return x < 0 || x >= columns || y < 0 || y >= ROWS ? -1 : x + columns * y;
    }

    public Cell get(int x, int y) {
        int i = index(x, y);
        return i < 0 ? null : grid[i];
    }

    public void set(int x, int y, Cell cell) {
        int i = index(x, y);
        if (i < 0) throw new IndexOutOfBoundsException(x + "," + y);
        grid[i] = cell;
    }

    public Result cycle(boolean powered) {
        return cycle(powered, false, 0);
    }

    /** coolantRoom is the smaller of available cold coolant and free hot tank volume, in mB. */
    public Result cycle(boolean powered, boolean fluidCooled, int coolantRoom) {
        return cycle(powered, fluidCooled, coolantRoom, 40f, 20);
    }

    public Result cycle(boolean powered, boolean fluidCooled, int coolantRoom, float huPerUnit, int huPerMb) {
        if (coolantRoom < 0 || huPerUnit <= 0 || !Float.isFinite(huPerUnit) || huPerMb <= 0)
            throw new IllegalArgumentException("Invalid coolant exchange settings");
        fluid = fluidCooled;
        output = 0;
        emitted = 0;
        limit = BASE_HEAT;
        heatEffect = 1;
        for (int i = 0; i < grid.length; i++) {
            if (grid[i] == null) continue;
            ReactorPart p = grid[i].part;
            switch (p.kind) {
                case URANIUM, MOX -> { if (powered) fuel(i, p, true); }
                case PLATE -> {
                    limit += p.rating;
                    heatEffect *= p.hull / 100f;
                }
                case EXCHANGER -> exchange(i, p);
                case VENT -> {
                    int before = grid[i].damage;
                    int absorbed = Math.min(heat, p.hull);
                    heat -= absorbed;
                    if (absorbed > 0) alter(i, absorbed);
                    // On failure IC2 clears the slot but finishes this vent's call on the old stack.
                    if (grid[i] != null) cool(i, p.rating);
                    else emitted += Math.min(before, p.rating);
                }
                case SPREAD -> {
                    for (int n : neighbours[i]) if (canHeat(n)) cool(n, p.rating);
                }
                case PACK -> {
                    for (int n : neighbours[i]) {
                        if (heat < 1000 && canHeat(n) && grid[n].thermalReading() < 1000) alter(n, 1);
                    }
                }
                default -> { }
            }
        }
        if (powered) {
            for (int i = 0; i < grid.length; i++) {
                if (grid[i] == null) continue;
                ReactorPart p = grid[i].part;
                if (p.kind == URANIUM || p.kind == MOX) {
                    fuel(i, p, false);
                    advance(i, 1, p.product());
                }
            }
        }
        // IC2 converts 40 HU per vented unit and spends 20 HU per mB of coolant.
        int hu = (int)(emitted * huPerUnit);
        int used = fluid ? Math.min(coolantRoom, hu / huPerMb) : 0;
        if (fluid) heat += (int)((hu - used * huPerMb) / huPerUnit);
        return new Result(heat, limit, fluid ? 0 : output * 5, emitted, used, heatEffect, explosionPower(), output);
    }

    private void fuel(int slot, ReactorPart fuel, boolean heatPass) {
        int base = 1 + fuel.rating / 2;
        for (int cell = 0; cell < fuel.rating; cell++) {
            int pulses = base;
            if (!heatPass) for (int j = 0; j < base; j++) power(fuel);
            for (int n : neighbours[slot]) {
                if (n < 0 || grid[n] == null) continue;
                ReactorPart other = grid[n].part;
                switch (other.kind) {
                    case URANIUM, MOX -> { if (!heatPass) power(other); }
                    case REFLECTOR -> {
                        if (!heatPass) power(fuel);
                        else if (other.capacity > 0) advance(n, 1, null);
                    }
                    case BREEDER -> {
                        if (heatPass) advance(n, heat / 3000 + (other == DEPLETED_ISOTOPE_FUEL_ROD ? 1 : 0), other.product());
                    }
                    default -> { continue; }
                }
                pulses++;
            }
            if (heatPass) {
                int amount = 2 * pulses * (pulses + 1);
                if (fuel.kind == MOX && fluid && heat > limit / 2) amount *= 2;
                int targets = 0;
                for (int n : neighbours[slot]) if (canHeat(n)) targets++;
                for (int n : neighbours[slot]) {
                    if (amount <= 0) break;
                    if (!canHeat(n)) continue;
                    int share = amount / targets--;
                    amount = amount - share + alter(n, share);
                }
                if (amount > 0) heat += amount;
            }
        }
    }

    private void power(ReactorPart p) {
        output += p.kind == MOX ? 4f * ((float)heat / limit) + 1f : 1f;
    }

    private void advance(int i, int amount, ReactorPart product) {
        Cell c = grid[i];
        if (c.damage + amount >= c.part.capacity) grid[i] = product == null ? null : new Cell(product);
        else grid[i] = new Cell(c.part, c.damage + amount);
    }

    private boolean canHeat(int i) {
        return i >= 0 && grid[i] != null && grid[i].acceptsHeat();
    }

    private void cool(int i, int amount) {
        emitted += amount + alter(i, -amount);
    }

    /** Signed remainder from IC2 ItemReactorHeatStorage and ItemReactorCondensator. */
    private int alter(int i, int delta) {
        Cell c = grid[i];
        int total = c.damage + delta;
        if (c.part.kind == CONDENSATOR) {
            if (delta < 0) return delta;
            grid[i] = new Cell(c.part, Math.min(c.part.capacity, total));
            return total - grid[i].damage;
        }
        if (total > c.part.capacity) {
            grid[i] = null;
            return c.part.capacity - total + 1;
        }
        grid[i] = new Cell(c.part, Math.max(0, total));
        return Math.min(total, 0);
    }

    private void exchange(int i, ReactorPart exchanger) {
        double own = grid[i].damage * 100.0 / exchanger.capacity;
        int net = 0;
        if (exchanger.rating > 0) {
            for (int n : neighbours[i]) {
                if (!canHeat(n)) continue;
                int capacity = grid[n].part.capacity;
                int moved = transfer(own, grid[n].thermalReading(), capacity, exchanger, false);
                net += alter(n, moved) - moved;
            }
        }
        if (exchanger.hull > 0) {
            int moved = transfer(own, heat, limit, exchanger, true);
            heat += moved;
            net -= moved;
        }
        alter(i, net);
    }

    private static int transfer(double own, int target, int capacity, ReactorPart part, boolean hull) {
        double other = target * 100.0 / capacity;
        double load = other + own / 2;
        int amount;
        if (load < .25) amount = 1;
        else if (load < .5) amount = part.rating / 8;
        else if (load < .75) amount = part.rating / 4;
        else if (load < 1) amount = part.rating / 2;
        else {
            double raw = capacity / 100.0 * load;
            amount = Math.min(hull ? part.hull : part.rating, hull ? (int)Math.round(raw) : (int)raw);
        }
        return Long.compare(Math.round(own * 10), Math.round(other * 10)) * amount;
    }

    private float explosionPower() {
        float base = 10, multiplier = 1;
        for (Cell c : grid) {
            if (c == null) continue;
            switch (c.part.kind) {
                case URANIUM, MOX -> base += 2 * c.part.rating;
                case REFLECTOR -> base--;
                case PLATE -> multiplier *= c.part.hull / 100f;
                case PACK -> multiplier *= 0.1f;
                default -> { }
            }
        }
        return Math.max(0, base * (heatEffect * multiplier));
    }
}
