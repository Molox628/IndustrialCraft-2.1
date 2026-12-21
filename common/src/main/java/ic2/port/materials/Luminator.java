package ic2.port.materials;

/** TileEntityLuminator uses 1/4 EU per lit tick. The grid only transfers whole EU. */
final class Luminator {
    static final int GRID = 5, MANUAL = 10_000;
    private int quarters;
    private boolean inverted;

    int quarters() { return quarters; }
    boolean inverted() { return inverted; }
    int comparator() { return Math.min(15, quarters * 15 / (4 * GRID)); }
    int demand() { return Math.max(0, (4 * GRID - quarters) / 4); }
    int manualSpace() { return (4 * MANUAL - quarters) / 4; }

    void restore(int stored, boolean invert) {
        quarters = stored >= 0 && stored <= 4 * MANUAL ? stored : 0;
        inverted = invert;
    }

    void insert(int eu, boolean manual) {
        if (eu < 0 || eu > (manual ? manualSpace() : demand())) throw new IllegalArgumentException("Luminator overflow");
        quarters += eu * 4;
    }

    void invert() { inverted = !inverted; }
    boolean tick(boolean signal) {
        if (signal == inverted || quarters == 0) return false;
        quarters--;
        return true;
    }
}
