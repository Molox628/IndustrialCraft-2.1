package ic2.api.energy;

/** Server EU network for Minecraft 26.4. Compile against the mod for either loader. */
public final class EnergyNet {
    public static final IEnergyNet instance = ic2.port.EnergyNetwork.INSTANCE;

    private EnergyNet() {}
}
