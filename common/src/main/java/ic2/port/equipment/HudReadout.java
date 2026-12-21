package ic2.port.equipment;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/** Shared readout arithmetic for GuiOverlayer. All 26.4 electric and fluid stores use integers. */
final class HudReadout {
    private static final MathContext PRECISION = new MathContext(3, RoundingMode.HALF_UP);
    private static final String[] PREFIX = {"", " k", " M", " G"};

    static int percent(int amount, int capacity) {
        return capacity <= 0 ? -1 : Math.clamp((100L * amount) / capacity, 0, 100);
    }

    /** The original electric tooltip uses three significant digits for each side of the fraction. */
    static String charge(int amount, int capacity) {
        return quantity(amount) + "/" + quantity(capacity) + " EU";
    }

    private static String quantity(int value) {
        if (value < 1000) return Math.max(value, 0) + " ";
        int unit = value >= 1_000_000_000 ? 3 : value >= 1_000_000 ? 2 : 1;
        return BigDecimal.valueOf(value, unit * 3).round(PRECISION).stripTrailingZeros().toPlainString() + PREFIX[unit];
    }

    private HudReadout() {}
}
