package ic2.port.energy;

import ic2.api.energy.EnergyNode;
import ic2.api.energy.Side;

/** A storage unit or bidirectional transformer with the marked face as its high side. */
public final class PowerUnit implements EnergyNode {
    public enum Kind {
        CESU(2, 300_000), MFE(3, 4_000_000), MFSU(4, 40_000_000),
        LV_TRANSFORMER(1), MV_TRANSFORMER(2), HV_TRANSFORMER(3), EV_TRANSFORMER(4);

        public final int tier, capacity;
        public final boolean transformer;
        Kind(int tier) {
            this.tier = tier;
            capacity = 8 * EnergyNode.packetSize(tier);
            transformer = true;
        }
        Kind(int tier, int capacity) {
            this.tier = tier;
            this.capacity = capacity;
            transformer = false;
        }
    }

    public final Kind kind;
    private final Runnable dirty;
    private int energy, mode;
    private Side front = Side.NORTH;
    private boolean powered;

    public PowerUnit(Kind kind) { this(kind, () -> {}); }
    public PowerUnit(Kind kind, Runnable dirty) {
        this.kind = kind;
        this.dirty = dirty;
    }
    public int energy() { return energy; }
    public int mode() { return mode; }
    public int modes() { return kind.transformer ? 3 : 7; }

    public void restore(int stored, int setting) {
        if (stored < 0 || stored > kind.capacity || setting < 0 || setting >= modes())
            throw new IllegalArgumentException("Invalid " + kind + " storage or mode");
        energy = stored;
        mode = setting;
    }
    public void configure(Side face, boolean redstone) {
        front = face;
        powered = redstone;
    }
    public void cycleMode() { mode = (mode + 1) % modes(); }
    public boolean stepUp() { return kind.transformer && (mode == 2 || mode == 0 && powered); }
    private boolean stepDown() { return kind.transformer && !stepUp(); }

    @Override public int sourceTier() { return kind.tier + (stepUp() ? 1 : 0); }
    @Override public int sinkTier() { return kind.tier + (stepDown() ? 1 : 0); }
    @Override public boolean emitsTo(Side side) { return (side == front) != stepDown(); }
    @Override public boolean acceptsFrom(Side side) { return !emitsTo(side); }
    @Override public int demandedEu() { return kind.capacity - energy; }
    @Override public int sourcePackets() {
        return Math.min(stepDown() ? 4 : 1, energy / EnergyNode.packetSize(sourceTier()));
    }
    @Override public int availableEu() {
        if (!outputEnabled(mode, powered, energy, kind.capacity, EnergyNode.packetSize(sourceTier()))) return 0;
        return sourcePackets() * EnergyNode.packetSize(sourceTier());
    }
    public boolean redstoneOutput() {
        return !kind.transformer && redstoneOutput(mode, energy, kind.capacity, EnergyNode.packetSize(sourceTier()));
    }
    public static boolean outputEnabled(int mode, boolean powered, int energy, int capacity, int packet) {
        return !powered || mode != 5 && (mode != 6 || energy > capacity - 20 * packet);
    }
    public static boolean redstoneOutput(int mode, int energy, int capacity, int packet) {
        return switch (mode) {
            case 1 -> energy >= capacity - 20 * packet;
            case 2 -> energy > packet && energy < capacity - packet;
            case 3 -> energy < capacity - packet;
            case 4 -> energy < packet;
            default -> false;
        };
    }
    @Override public void extractEu(int amount) {
        if (amount < 0 || amount > energy) throw new IllegalArgumentException("EU underflow");
        energy -= amount;
        if (amount != 0) dirty.run();
    }
    @Override public void insertEu(int amount) {
        if (amount < 0 || amount > demandedEu()) throw new IllegalArgumentException("EU overflow");
        energy += amount;
        if (amount != 0) dirty.run();
    }
}
