package ic2.port.dynamite;

/** Values from EntityDynamite, BlockDynamite and PointExplosion. */
public final class Dynamite {
    public static final int THROWN = 100, PLACED = 40, CHAIN = 5;
    public static final int DAMAGE = 20, MAX_GROUND_TICKS = 200;
    public static final double SPREAD = .0075, SETBACK = .05;
    public static final float GRAVITY = .04F, AIR_DRAG = .98F, WATER_DRAG = .75F;
    public static final float POWER = 1;

    /** EntityDynamite emits smoke just after the ordinary decrement, before the contact and water adjustments. */
    public static boolean smoke(int fuse) { return fuse > 0 && fuse <= THROWN && (fuse & 1) != 0; }

    public static int advance(int fuse, boolean attached, boolean water) {
        return advance(fuse, attached, water, attached);
    }

    /** When the support disappears the tick still starts on the stick but ends in free flight. */
    public static int advance(int fuse, boolean wasAttached, boolean water, boolean held) {
        int next = fuse - (wasAttached ? 4 : 1);
        return water && !held ? Math.min(next, Integer.MAX_VALUE - 2000) + 2000 : next;
    }

    public static float bounce(float random) { return .75F - random; }
    public static boolean affected(float resistance) { return resistance < POWER * 10; }
    private Dynamite() {}
}
