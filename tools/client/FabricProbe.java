package ic2probe;

public final class FabricProbe implements net.fabricmc.api.ModInitializer, net.fabricmc.api.ClientModInitializer {
    @Override public void onInitialize() {
        if (SamplePanel.ENABLED)
            net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.BLOCK,
                    SamplePanel.ID, SamplePanel.create());
    }

    @Override public void onInitializeClient() {
        if (SamplePanel.ENABLED)
            dev.architectury.registry.client.rendering.ColorHandlerRegistry.registerBlockColors(
                    state -> SamplePanel.TINT, SamplePanel.block);
        UXProbe.init();
    }
}
