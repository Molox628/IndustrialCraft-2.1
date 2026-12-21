package ic2.port.energy;

import ic2.api.energy.ElectricDevice;
import ic2.port.transport.LegacyVariant;

/** The Experimental battery catalogue. Transfer limits are EU per device tick. */
public enum Battery implements ElectricDevice {
    RE_BATTERY(1, 10_000, 100),
    ADVANCED_RE_BATTERY(2, 100_000, 256),
    ENERGY_CRYSTAL(3, 1_000_000, 2048),
    LAPOTRON_CRYSTAL(4, 10_000_000, 8092),
    CHARGING_RE_BATTERY(1, 40_000, 128),
    ADVANCED_CHARGING_RE_BATTERY(2, 400_000, 1024),
    CHARGING_ENERGY_CRYSTAL(3, 4_000_000, 8192),
    CHARGING_LAPOTRON_CRYSTAL(4, 40_000_000, 32768);

    private final int tier, capacity, limit;
    Battery(int tier, int capacity, int limit) {
        this.tier = tier;
        this.capacity = capacity;
        this.limit = limit;
    }
    @Override public int tier() { return tier; }
    @Override public int capacity() { return capacity; }
    @Override public int transferLimit() { return limit; }
    @Override public boolean canProvideEnergy() { return true; }

    public boolean automatic() { return name().contains("CHARGING_"); }
    public boolean active(long tick, int mode) {
        return automatic() && (mode == 0 || mode == 2) && Math.floorMod(tick, 10) < tier;
    }
    /** ElectricItemManager first quantizes charge into 26 damage steps. ItemBattery then rounds
     * that damage to one of five sprites. Rounding the raw charge gives different thresholds. */
    public int stage(int charge) {
        int damage = LegacyVariant.electricMetadata(charge, capacity);
        return 4 - (damage * 4 + 13) / 26;
    }

    public static int transfer(ElectricDevice device, int tier, int charge, int amount, boolean discharge) {
        if (amount <= 0 || charge < 0 || charge > device.capacity() || device.tier() > tier
                || (discharge && !device.canProvideEnergy())) return 0;
        int available = discharge ? charge : device.capacity() - charge;
        return Math.min(Math.min(amount, device.transferLimit()), available);
    }
}
