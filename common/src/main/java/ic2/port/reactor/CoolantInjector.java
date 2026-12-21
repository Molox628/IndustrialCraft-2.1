package ic2.port.reactor;

/** Shared rules for redstone (RSH) and lapis (LZH) coolant injectors. */
final class CoolantInjector {
    static final int CAPACITY = 48_000, COST = 1_000;
    static final int INPUTS = 9, UPGRADES = 4, DISCHARGE = INPUTS + UPGRADES, SIZE = DISCHARGE + 1;

    static boolean eligible(ReactorPart target, ReactorPart actual, int damage) {
        return target == actual && target.kind == ReactorPart.Kind.CONDENSATOR
                && damage <= target.capacity && damage * 100L > target.capacity * 85L;
    }

    static int budget(int eu, int blocks) {
        return Math.max(0, Math.min(blocks, Math.min(eu, CAPACITY) / COST));
    }

    // Older 26.4 saves have coolant in 0..8. The original GUI displays the four upgrades first.
    static int physical(int slot) {
        java.util.Objects.checkIndex(slot, DISCHARGE);
        return slot < UPGRADES ? INPUTS + slot : slot - UPGRADES;
    }

    static int x(int slot) { return slot < UPGRADES ? 152 : 62 + physical(slot) % 3 * 18; }
    static int y(int slot) { return slot < UPGRADES ? 8 + slot * 18 : 17 + physical(slot) / 3 * 18; }

    private CoolantInjector() {}
}
