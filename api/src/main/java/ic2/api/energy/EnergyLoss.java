package ic2.api.energy;

/**
 * Fractional transmission losses owed by a whole-EU producer, in thousandths of an EU.
 * Keep one instance on the physical source, shared by all of its output ports. Save
 * {@link #milliEu()} alongside its stored energy and restore it when loading the source.
 */
public final class EnergyLoss {
    public interface Owner {
        EnergyLoss outputLoss();
    }

    private int milliEu;

    public int milliEu() { return milliEu; }

    /** Absent or invalid records start without debt. This value never credits EU. */
    public void restore(int value) {
        milliEu = value >= 0 && value < 1000 ? value : 0;
    }
}
