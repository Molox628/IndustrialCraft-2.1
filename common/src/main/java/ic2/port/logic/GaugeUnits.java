package ic2.port.logic;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/** IC² displays the number and its SI prefix separately, even when the prefix is empty. */
public final class GaugeUnits {
    private static final MathContext PRECISION = new MathContext(4, RoundingMode.HALF_UP);
    private static final String[] PREFIX = { "", "k", "M", "G", "T", "P", "E" };

    private GaugeUnits() {}

    public static String amount(long units) {
        var number = BigDecimal.valueOf(units);
        int group = (number.precision() - 1) / 3;
        String digits = number.movePointLeft(group * 3).round(PRECISION).stripTrailingZeros().toPlainString();
        return digits + " " + PREFIX[group];
    }

    public static String energy(long stored, long capacity) {
        return amount(stored) + "/" + amount(capacity) + " EU";
    }
}
