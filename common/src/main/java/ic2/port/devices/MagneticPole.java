package ic2.port.devices;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;

/** IC2 iron fence motion. Search the connected pole in both directions, nearest level first. */
public final class MagneticPole {
    public static final int RANGE=20, COST=2;

    public static boolean metal(String id) {
        return switch (id) {
            case "minecraft:iron_boots","minecraft:golden_boots","minecraft:chainmail_boots",
                 "ic2:bronze_boots","ic2:static_boots","ic2:nano_boots","ic2:quantum_boots" -> true;
            default -> false;
        };
    }

    public static double accelerate(double velocity,boolean metal,boolean slow,boolean sneaking) {
        if (sneaking) return velocity;
        double next=velocity+.075;
        if (next>0) next*=1.03;
        return Math.min(next,slow ? .1 : metal ? 1.5 : .5);
    }

    /** The probe returns null where the pole ends or has a horizontal fence attached. */
    public static <T> List<T> nearest(IntFunction<List<T>> probe) {
        List<T> here=probe.apply(0);
        if (here==null) return List.of();
        if (!here.isEmpty()) return here;
        boolean lower=true, upper=true;
        var found=new ArrayList<T>();
        for (int dy=1; dy<=RANGE && (lower || upper); dy++) {
            if (lower) {
                var below=probe.apply(-dy);
                if (below==null) lower=false;
                else found.addAll(below);
            }
            if (upper) {
                var above=probe.apply(dy);
                if (above==null) upper=false;
                else found.addAll(above);
            }
            if (!found.isEmpty()) break;
        }
        return found;
    }

    /** This port stores integer EU. Rotate indivisible remainders across the participating sources. */
    public static int cost(int index,int count,long tick) {
        return COST/count+(Math.floorMod(index-tick,count)<COST%count ? 1 : 0);
    }
    private MagneticPole() {}
}
