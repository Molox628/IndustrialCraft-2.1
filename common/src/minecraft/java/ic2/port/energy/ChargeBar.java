package ic2.port.energy;

import ic2.port.transport.LegacyVariant;
import net.minecraft.util.Mth;

/** IC2 electric items have 27 durability steps. The last step is reserved for breakage. */
public final class ChargeBar {
    private ChargeBar() {}
    private static float fraction(int eu, int capacity) {
        return 1f - LegacyVariant.electricMetadata(eu,capacity) / 27f;
    }
    public static int width(int eu, int capacity) {
        return Math.round(13f * fraction(eu,capacity));
    }
    public static int color(int eu, int capacity) {
        return Mth.hsvToRgb(fraction(eu,capacity) / 3f,1f,1f);
    }
}
