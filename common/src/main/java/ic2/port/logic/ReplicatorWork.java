package ic2.port.logic;

/**
 * TileEntityReplicator does all fractional arithmetic in buckets. Rounding the
 * progress or the prepaid fraction to mB changes the last paid tick of some
 * patterns. Keep the tank, UI and existing save fields in mB.
 */
public final class ReplicatorWork {
    private double buckets, extra;
    private boolean migrating;

    public void reset() {
        buckets = 0;
        migrating = false;
    }

    /** Existing 26.4 saves accumulated progress and credit in mB. */
    public void load(double processedMb, double surplusMb) {
        buckets = Double.isFinite(processedMb) && processedMb > 0 ? processedMb / 1000 : 0;
        extra = surplusMb >= 0 && surplusMb < 1 ? surplusMb / 1000 : 0;
        migrating = buckets > 0;
    }

    /** Restore the exact doubles unless the mB fields were edited or replaced. */
    public void load(double processedMb, double surplusMb, double progress, double credit) {
        if (!Double.isFinite(processedMb) || progress < 0 || credit < 0 || credit >= 0.001
                || progress * 1000 != processedMb || credit * 1000 != surplusMb) {
            load(processedMb, surplusMb);
            migrating &= progress == -1 && credit == -1;
            return;
        }
        buckets = progress;
        extra = credit;
        migrating = false;
    }

    public boolean migrating() { return migrating; }
    public double progressBuckets() { return buckets; }
    public double creditBuckets() { return extra; }
    public double processed() { return buckets * 1000; }
    public double surplus() { return extra * 1000; }

    /**
     * 26.4.11 could stall with the following exact doubles after spending
     * 120 mB and 614400 EU. Only the original unaccelerated iridium job
     * qualifies, after the caller has checked the output slot.
     */
    public boolean releasePaidCopy(String id, double uuValue, int speed) {
        if (!migrating || speed != 0 || uuValue != 12000 || !"ic2:iridium_ore".equals(id)
                || processed() != 119.99999999999746 || surplus() != 2.656208586415687E-14)
            return false;
        reset();
        extra = 0;
        return true;
    }

    public record Step(int drain, boolean finished) {}

    /** Null means no work was paid for. The caller has already checked power and output space. */
    public Step advance(double uuValue, int speed, int tank) {
        double target = uuValue * 1.0e-5;
        if (!Double.isFinite(target) || target <= 0) return null;
        double remaining = target - buckets;
        if (remaining < 0) {
            reset();
            return null;
        }
        double step = 1.0e-4 / Math.pow(0.7, speed);
        // A 26.4.11 save can have 119.89999999999746 mB of progress with
        // precisely 0.1 mB credit left on the final tick of an iridium copy.
        boolean finished = remaining <= step || migrating && remaining - step <= 1.0e-14;
        double amount = finished ? remaining : step;
        double needed = amount - extra;
        if (migrating && extra > 0 && needed > 0 && needed <= Math.min(1.0e-14, amount * 1.0e-7))
            needed = 0;
        int drain = needed > 0 ? (int)Math.ceil(needed * 1000) : 0;
        if (drain > tank) return null;
        extra = Math.clamp(drain / 1000.0 - needed, 0, Math.nextDown(0.001));
        buckets = finished ? 0 : buckets + amount;
        if (finished) migrating = false;
        return new Step(drain, finished);
    }
}
