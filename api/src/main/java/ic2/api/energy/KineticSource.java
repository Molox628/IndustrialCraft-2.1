package ic2.api.energy;

/** A kinetic output. Respect output direction, per-tick bandwidth and the requested amount. */
public interface KineticSource {
    int drawKinetic(Side side, int amount, boolean simulate);
}
