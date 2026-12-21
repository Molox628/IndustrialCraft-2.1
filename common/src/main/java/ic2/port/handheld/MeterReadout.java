package ic2.port.handheld;

import ic2.port.energy.EnergyGrid.Measurement;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/** ContainerMeter's live statistics. Four 16-bit menu values carry each double without truncation. */
final class MeterReadout {
    enum Mode {
        IN("EnergyIn", 0), OUT("EnergyOut", 40), GAIN("EnergyGain", 120), VOLTAGE("Voltage", 80);
        final String suffix;
        final int v;
        Mode(String suffix, int v) { this.suffix = suffix; this.v = v; }
    }

    static final int RESET = 4, FIELDS = 17;
    private Mode mode = Mode.IN;
    private long count;
    private double min, max, average;

    boolean select(int button) {
        if (button < 0 || button > RESET) return false;
        if (button != RESET) mode = Mode.values()[button];
        count = 0;
        average = min = max = 0;
        return true;
    }

    void sample(Measurement reading) {
        double value = switch (mode) {
            case IN -> reading.input();
            case OUT -> reading.output();
            case GAIN -> reading.input() - reading.output();
            case VOLTAGE -> reading.voltage();
        };
        if (count == 0) min = max = average = value;
        else {
            min = Math.min(min, value);
            max = Math.max(max, value);
            average = (average * count + value) / (count + 1);
        }
        count++;
    }
    Mode mode() { return mode; }
    long seconds() { return count / 20; }
    double average() { return average; }
    double min() { return min; }
    double max() { return max; }

    int word(int index) {
        if (index == 0) return mode.ordinal();
        long bits = switch ((index - 1) / 4) {
            case 0 -> count;
            case 1 -> Double.doubleToLongBits(average);
            case 2 -> Double.doubleToLongBits(min);
            default -> Double.doubleToLongBits(max);
        };
        return (int)(bits >>> (((index - 1) % 4) * 16)) & 65535;
    }
    void word(int index, int value) {
        if (index == 0) {
            if (value >= 0 && value < Mode.values().length) mode = Mode.values()[value];
            return;
        }
        int offset = ((index - 1) % 4) * 16;
        long bits = ((long)value & 65535) << offset, keep = ~(65535L << offset);
        switch ((index - 1) / 4) {
            case 0 -> count = count & keep | bits;
            case 1 -> average = Double.longBitsToDouble(Double.doubleToRawLongBits(average) & keep | bits);
            case 2 -> min = Double.longBitsToDouble(Double.doubleToRawLongBits(min) & keep | bits);
            case 3 -> max = Double.longBitsToDouble(Double.doubleToRawLongBits(max) & keep | bits);
        }
    }

    private static final MathContext SIX_DIGITS = new MathContext(6, RoundingMode.HALF_UP);
    static String format(double value) {
        if (value == 0 || !Double.isFinite(value)) return "0 ";
        int power = (int)Math.floor(Math.log10(Math.abs(value)) / 3);
        String prefix = power >= -8 && power <= 8 ? "yzafpnµm kMGTPEZY".substring(8 + power, 9 + power).strip()
                : "E" + power * 3;
        return BigDecimal.valueOf(value).scaleByPowerOfTen(-3 * power).round(SIX_DIGITS)
                .stripTrailingZeros().toPlainString() + " " + prefix;
    }
}
