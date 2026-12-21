package ic2probe;

@net.neoforged.fml.common.Mod(value="ic2probe",dist=net.neoforged.api.distmarker.Dist.CLIENT)
public final class NeoProbe {
    public NeoProbe(net.neoforged.bus.api.IEventBus bus) {
        if (SamplePanel.ENABLED) {
            bus.addListener((net.neoforged.neoforge.registries.RegisterEvent event) ->
                    event.register(net.minecraft.core.registries.Registries.BLOCK, SamplePanel.ID, SamplePanel::create));
            bus.addListener((net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.BlockTintSources event) ->
                    event.register(java.util.List.of(state -> SamplePanel.TINT), SamplePanel.block));
        }
        UXProbe.init();
    }
}
