package ic2.port.mining;

/** TileEntityPump.setUpgradestat and InvSlotUpgrade. Even a very short cycle pumps at most once. */
public record PumpProfile(int ticks, int demand, int capacity) {
    public static final PumpProfile BASE = of(0, 0);
    public static PumpProfile of(int speed, int storage) {
        if (speed < 0 || speed > 256 || storage < 0 || storage > 256) throw new IllegalArgumentException("Upgrade count");
        double length = 20 * Math.pow(.7, speed);
        int ticks = Math.max(1, (int)Math.round(length * Math.ceil(1 / length)));
        int cost = (int)Math.min(Integer.MAX_VALUE, Math.round(Math.pow(1.6, speed)));
        int capacity = (int)Math.min(Integer.MAX_VALUE, 20L + 10000L * storage + (long)ticks * cost);
        return new PumpProfile(ticks, cost, capacity);
    }
    public int rescale(int progress, int previousDuration) {
        if (previousDuration < 1 || previousDuration > 20 || progress < 0 || progress > previousDuration)
            throw new IllegalArgumentException("Pump progress");
        return (int)Math.floor((double)progress * ticks / previousDuration + .1);
    }
    public boolean hasReserve(int energy) { return energy >= (long)demand * ticks; }
}
