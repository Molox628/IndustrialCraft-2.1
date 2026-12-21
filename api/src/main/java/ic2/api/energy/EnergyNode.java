package ic2.api.energy;

import ic2.api.energy.tile.IOverloadHandler;

/**
 * Server-side EU endpoint. A block may be both a source and a sink. Override the tier,
 * quantity and mutation methods for each supported role. A negative tier disables that role.
 * Offers and demands are sampled once after machines tick. The side, role and tier queries
 * must be stable for that tick. Mutations must mark the owner dirty without modifying
 * any other nodes. Sources can implement {@link EnergyLoss.Owner} to persist fractional
 * line losses across saves when loss rounding is disabled.
 */
public interface EnergyNode extends IOverloadHandler, EnergySides {
    default int sourceTier() { return -1; }
    default int sourcePackets() { return 1; }
    default int availableEu() { return 0; }
    default void extractEu(int amount) { throw new UnsupportedOperationException("Not an EU source"); }

    default int sinkTier() { return -1; }
    default int demandedEu() { return 0; }
    default void insertEu(int amount) { throw new UnsupportedOperationException("Not an EU sink"); }

    /**
     * Receive a packet moving in the indicated direction. As in Experimental's
     * EnergyPath, an entry on the west face has direction EAST. The tier is derived
     * from the physical packet after cable losses. Return the REJECTED portion, in
     * [0, amount]. A simulation must have no side effects. The default accepts all
     * of the sampled demand via {@link #insertEu(int)}. An override may accept less
     * and must then store exactly the accepted amount on a real transfer.
     */
    default int injectEnergy(Side direction, int amount, int tier, boolean simulate) {
        if (!simulate) insertEu(amount);
        return 0;
    }

    /** Return true if the endpoint handled an overvoltage event itself. */
    @Override default boolean onOverload(int tier) { return false; }

    /** Experimental's signed meter and injection tier. Device ratings use {@link #tierFor}. */
    static int voltage(double eu) {
        return eu <= 0 ? 0 : (int)Math.ceil(Math.log(eu / 8.0) / Math.log(4.0));
    }

    /** Legacy power table, including the high-tier double values beyond an int endpoint. */
    static double powerFromTier(int tier) {
        if (tier < 0) throw new IllegalArgumentException("Invalid EU tier " + tier);
        return tier >= 30 ? 0x1.0p63 : Math.scalb(8.0, 2 * tier);
    }

    static int packetSize(int tier) {
        if (tier < 0) throw new IllegalArgumentException("Invalid EU tier " + tier);
        // A machine can stack many transformer upgrades. Tiers >= 14 accept
        // every positive pulse that fits a whole-EU int endpoint.
        return tier >= 14 ? Integer.MAX_VALUE : 8 << (2 * tier);
    }

    static int tierFor(int eu) {
        int tier = 0;
        while (tier < 14 && packetSize(tier) < eu) tier++;
        return tier;
    }
}
