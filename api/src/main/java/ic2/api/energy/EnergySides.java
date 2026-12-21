package ic2.api.energy;

/** Optional physical-port restrictions, relative to the owning block. */
public interface EnergySides {
    default boolean emitsTo(Side side) { return true; }
    default boolean acceptsFrom(Side side) { return true; }
}
