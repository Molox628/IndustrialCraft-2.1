package ic2.port.equipment;

import ic2.api.energy.ElectricDevice;
import java.util.Locale;

/** Experimental item capacities and per-action costs, expressed in EU. */
public enum Gear implements ElectricDevice {
    DRILL(1, 30_000, 100, 50, 8),
    DIAMOND_DRILL(1, 30_000, 100, 80, 16),
    IRIDIUM_DRILL(3, 300_000, 1000, 800, 24),
    CHAINSAW(1, 30_000, 100, 100, 12),
    ELECTRIC_HOE(1, 10_000, 100, 50, 16),
    ELECTRIC_TREETAP(1, 10_000, 100, 50, 0),
    ELECTRIC_WRENCH(1, 12_000, 250, 100, 0),
    NANO_SABER(3, 160_000, 500, 400, 4),
    MINING_LASER(3, 300_000, 512, 1250, 0),
    SCANNER(1, 100_000, 128, 50, 0),
    ADVANCED_SCANNER(2, 1_000_000, 512, 250, 0),
    BATPACK(1, 60_000, 100, Slot.CHEST, "batpack"),
    ADVANCED_BATPACK(2, 600_000, 1000, Slot.CHEST, "advbatpack"),
    ENERGY_PACK(3, 2_000_000, 1000, Slot.CHEST, "energypack"),
    LAPPACK(4, 20_000_000, 2500, Slot.CHEST, "lappack"),
    JETPACK_ELECTRIC(1, 30_000, 60, Slot.CHEST, "jetpack"),
    NIGHTVISION_GOGGLES(1, 200_000, 200, Slot.HEAD, "nightvision"),
    NANO_HELMET(Slot.HEAD, false),
    NANO_CHESTPLATE(Slot.CHEST, false),
    NANO_LEGGINGS(Slot.LEGS, false),
    NANO_BOOTS(Slot.FEET, false),
    QUANTUM_HELMET(Slot.HEAD, true),
    QUANTUM_CHESTPLATE(Slot.CHEST, true),
    QUANTUM_LEGGINGS(Slot.LEGS, true),
    QUANTUM_BOOTS(Slot.FEET, true),
    SOLAR_HELMET(0, 0, 0, Slot.HEAD, "solar"),
    STATIC_BOOTS(0, 0, 0, Slot.FEET, "rubber");

    public enum Slot { HAND, HEAD, CHEST, LEGS, FEET }
    public final Slot slot;
    public final String asset;
    public final int cost, speed;
    private final int tier, capacity, limit;

    Gear(int tier, int capacity, int limit, int cost, int speed) {
        this(tier, capacity, limit, cost, speed, Slot.HAND, null);
    }
    Gear(int tier, int capacity, int limit, Slot slot, String asset) {
        this(tier, capacity, limit, 0, 0, slot, asset);
    }
    Gear(Slot slot, boolean quantum) {
        this(quantum ? 4 : 3, quantum ? 10_000_000 : 1_000_000, quantum ? 12000 : 1600,
                quantum ? 20000 : 5000, 0, slot, quantum ? "quantum" : "nano");
    }
    Gear(int tier, int capacity, int limit, int cost, int speed, Slot slot, String asset) {
        this.tier = tier;
        this.capacity = capacity;
        this.limit = limit;
        this.cost = cost;
        this.speed = speed;
        this.slot = slot;
        this.asset = asset;
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }
    @Override public int tier() { return tier; }
    @Override public int capacity() { return capacity; }
    @Override public int transferLimit() { return limit; }
    @Override public boolean canProvideEnergy() {
        return this == BATPACK || this == ADVANCED_BATPACK || this == ENERGY_PACK || this == LAPPACK;
    }
    public boolean suit() { return slot != Slot.HAND && cost > 0; }
    public int scannerRadius() { return this == SCANNER ? 6 : this == ADVANCED_SCANNER ? 12 : 0; }
    public boolean vision() {
        return this == NIGHTVISION_GOGGLES || this == NANO_HELMET || this == QUANTUM_HELMET;
    }

    /** ItemArmorElectric#getArmorDisplay contributes only when at least one hit can be funded. */
    public int displayedArmor(int charge) {
        return suit() && charge >= cost ? (int)Math.round(20 * protection()) : 0;
    }

    /** ItemNanoSaber requests 300,000 EU from a quantum piece, but the tier-3 discharge
     * is rejected by ElectricItemManager on tier-4 armour. A discharged piece still breaks. */
    public int saberDrain(int stored) {
        if (!suit() || tier > NANO_SABER.tier()) return 0;
        return Math.clamp(stored, 0, tier == 3 ? 48_000 : 300_000);
    }

    /** Absorption fractions before normalisation, as in ItemArmorElectric. */
    public double protection() {
        if (!suit()) return 0;
        double base = switch (slot) {
            case HEAD, FEET -> .15;
            case CHEST -> .40;
            case LEGS -> .30;
            default -> 0;
        };
        return base * (tier == 3 ? .9 : slot == Slot.CHEST ? 1.2 : 1);
    }
}
