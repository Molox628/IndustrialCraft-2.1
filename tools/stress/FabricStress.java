package ic2stress;

public final class FabricStress implements net.fabricmc.api.ModInitializer {
    @Override public void onInitialize() { Stress.install(); }
}
