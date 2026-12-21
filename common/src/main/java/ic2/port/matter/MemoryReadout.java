package ic2.port.matter;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/** The pattern tooltip expresses volume in SI buckets with four significant figures. */
public final class MemoryReadout {
    private static final String[] UNITS={"pB","nB","µB","mB","B","kB","MB","GB"};
    private static final MathContext FOUR=new MathContext(4,RoundingMode.HALF_UP);

    public static String volume(double milliBuckets) {
        if (!Double.isFinite(milliBuckets) || milliBuckets<0) return "";
        if (milliBuckets==0) return "0 B";
        var amount=BigDecimal.valueOf(milliBuckets);
        int index=3;
        while (amount.compareTo(BigDecimal.ONE)<0 && index>0) {
            amount=amount.movePointRight(3);
            index--;
        }
        while (amount.compareTo(BigDecimal.valueOf(1000))>=0 && index+1<UNITS.length) {
            amount=amount.movePointLeft(3);
            index++;
        }
        return amount.round(FOUR).stripTrailingZeros().toPlainString()+" "+UNITS[index];
    }

    private MemoryReadout() {}
}
