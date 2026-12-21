package ic2.port.generation;

/**
 * Steam KU is work available for one network pass, not accumulated EU. In 1.12.2
 * the initial change step defers the second pass until just before the third.
 * Keep the two pulses separate even when their sum would fit a single packet.
 */
public final class TurbineOutput {
    private int delay = 2;
    private double queued;
    private int previous, current, used;
    private double firstFraction, fraction, currentRate;

    public int delay() { return delay; }
    public double queued() { return queued; }

    public void restore(int delay, double queued) {
        this.delay = Math.clamp(delay,0,2);
        this.queued = this.delay == 0 && queued > 0 && Double.isFinite(queued)
                ? Math.min(queued,Integer.MAX_VALUE) : 0;
        previous = current = used = 0;
    }

    /** Call once per ticking converter, after all its neighbors have ticked. */
    public void start(double power, double credit, int stored) {
        if (!Double.isFinite(power) || power < 0) power = 0;
        previous = current = used = 0;
        currentRate = 0;
        firstFraction = fraction = credit;
        if (delay > 0) {
            if (--delay == 0) queued = Math.min(Integer.MAX_VALUE, power);
            return;
        }
        // Old saved converters or an earlier non-steam source can still contain real EU.
        int room = Integer.MAX_VALUE - stored;
        double first = Math.min(room, queued);
        queued = 0;
        previous = Math.min(room,(int)(first + fraction + 1e-9));
        firstFraction = fraction = Math.max(0,first + fraction - previous);
        room -= previous;
        currentRate = Math.min(room, power);
        current = Math.min(room,(int)(currentRate + fraction + 1e-9));
        fraction = Math.max(0,currentRate + fraction - current);
    }

    public int offered() { return previous + current - used; }
    public int peak() { return Math.max(previous,current); }
    public int count(int stored) { return (stored > 0 ? 1 : 0) + (previous > 0 ? 1 : 0) + (current > 0 ? 1 : 0); }
    public int limit(int index, int stored) {
        if (stored > 0 && index-- == 0) return stored;
        if (previous > 0 && index-- == 0) return previous;
        return current;
    }

    /** Keep fractional credit for a delivered pulse. Unused mechanical power dissipates. */
    public double finish(double credit) {
        // If the previous pulse consumed a fraction but the current one was
        // rejected, reusing the input credit here could mint one EU on every retry.
        double next = offered() == 0 ? fraction : used >= previous && previous > 0 ? firstFraction : credit;
        previous = current = used = 0;
        return next;
    }

    public double production() {
        int drawn = Math.max(0,used - previous);
        return drawn > 0 && drawn == current ? currentRate : drawn;
    }

    public void draw(int amount) {
        if (amount < 0 || amount > offered()) throw new IllegalArgumentException("Invalid steam draw");
        used += amount;
    }
}
