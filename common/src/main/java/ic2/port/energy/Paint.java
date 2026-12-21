package ic2.port.energy;

import java.util.Locale;
import java.util.function.BooleanSupplier;

/** Ic2Color order, independent of the order of Minecraft's dye enum. */
public enum Paint {
    BLACK, BLUE, BROWN, CYAN, GRAY, GREEN, LIGHT_BLUE, LIGHT_GRAY, LIME, MAGENTA,
    ORANGE, PINK, PURPLE, RED, WHITE, YELLOW;

    public static final int USES = 32;

    public String id() { return name().toLowerCase(Locale.ROOT); }

    /** Black restores the uncoloured conductor, which may bridge any two colours. */
    public boolean connects(Paint neighbor) {
        return this == BLACK || neighbor == BLACK || this == neighbor;
    }

    /** Called only on successful use. A negative result returns the plain roller. */
    public static int afterUse(int damage, boolean refill, BooleanSupplier consumeDye) {
        if (damage < USES - 1) return damage + 1;
        return refill && consumeDye.getAsBoolean() ? 0 : -1;
    }
}
