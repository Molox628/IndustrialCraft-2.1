package ic2.api.energy;

/** Server thread only. Return and deduct at most the requested heat in HU. */
public interface HeatSource {
    int drawHeat(int amount);

    /** Face pointing away from this source and into the consumer. */
    default int drawHeat(Side side, int amount) { return drawHeat(amount); }

    /** Maximum output in HU/t, without withdrawing heat. Zero if unknown or disconnected. */
    default int maxHeat(Side side) { return 0; }
}
