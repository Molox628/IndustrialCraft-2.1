package ic2.port.rotors;

import java.util.Locale;

public enum Blueprint {
    BLANK(0, 0), CHILLING(2000, 50), CULTIVATION(4000, 40), DESERTIFICATION(2500, 40),
    FLATIFICATION(4000, 40), IRRIGATION(3000, 60), MUSHROOM(8000, 25);

    public final int cost, range;
    Blueprint(int cost, int range) { this.cost = cost; this.range = range; }
    public String id() { return "tfbp_" + name().toLowerCase(Locale.ROOT); }
    public int radius(int failures, boolean previousSuccess) {
        return radius(range,failures,previousSuccess);
    }
    static int radius(int range,int failures,boolean previousSuccess) {
        return previousSuccess ? range / 10 : range * (Math.clamp(failures, 0, 4) + 1) / 5;
    }
    public int cost(boolean success) { return success ? cost : cost / 10; }
}
