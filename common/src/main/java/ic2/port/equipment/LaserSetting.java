package ic2.port.equipment;

/** A block-targeted 3x3 shot consumes 3000 EU like a horizontal shot in ItemToolMiningLaser.onItemUseFirst. */
public enum LaserSetting {
    MINING(1250, 5), LOW_FOCUS(100, 5), LONG_RANGE(5000, 20), HORIZONTAL(3000, 5),
    SUPER_HEAT(2500, 8), SCATTER(10000, 12), EXPLOSIVE(5000, 12), THREE_BY_THREE(3000, 5);

    public final int cost, power;
    LaserSetting(int cost, int power) { this.cost = cost; this.power = power; }
    public boolean aimed() { return this == HORIZONTAL || this == THREE_BY_THREE; }
    public LaserSetting next() { return values()[(ordinal() + 1) % values().length]; }
    public static LaserSetting from(int id) { return id < 0 || id >= values().length ? MINING : values()[id]; }
    public double remaining(double power, double hardness) {
        return hardness < 0 ? -1 : power - hardness / 1.5;
    }
}
