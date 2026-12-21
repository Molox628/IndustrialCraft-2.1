package ic2.port.neoforge;

import ic2.port.client.MachineScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;

@Mod(value = "ic2", dist = Dist.CLIENT)
public final class NeoClient {
    public NeoClient(net.neoforged.bus.api.IEventBus bus) {
        bus.addListener(NeoClient::registerColors);
        ic2.port.client.ClientAssets.register();
        MachineScreen.register();
        ic2.port.client.IndustrialTooltip.register();
        ic2.port.client.CellTooltip.register();
        bus.addListener((net.neoforged.neoforge.registries.RegisterEvent event) ->
                event.register(net.minecraft.client.core.registries.ClientRegistries.CONDITIONAL_ITEM_MODEL_PROPERTY_TYPE,
                        ic2.port.handheld.ToolboxOpen.ID, () -> ic2.port.handheld.ToolboxOpen.CODEC));
        bus.addListener((net.neoforged.neoforge.registries.RegisterEvent event) ->
                event.register(net.minecraft.client.core.registries.ClientRegistries.RANGE_SELECT_ITEM_MODEL_PROPERTY_TYPE,
                        ic2.port.energy.BatteryStage.ID, () -> ic2.port.energy.BatteryStage.CODEC));
        bus.addListener((net.neoforged.neoforge.registries.RegisterEvent event) ->
                event.register(net.minecraft.client.core.registries.ClientRegistries.CONDITIONAL_ITEM_MODEL_PROPERTY_TYPE,
                        ic2.port.equipment.SaberActive.ID, () -> ic2.port.equipment.SaberActive.CODEC));
        bus.addListener((net.neoforged.neoforge.registries.RegisterEvent event) ->
                event.register(net.minecraft.client.core.registries.ClientRegistries.RANGE_SELECT_ITEM_MODEL_PROPERTY_TYPE,
                        ic2.port.transport.UpgradeDirection.ID, () -> ic2.port.transport.UpgradeDirection.CODEC));
        bus.addListener((net.neoforged.neoforge.registries.RegisterEvent event) ->
                event.register(net.minecraft.client.core.registries.ClientRegistries.ITEM_MODEL_TYPE,
                        ic2.port.client.CellWindow.ID, () -> ic2.port.client.CellWindow.CODEC));
        bus.addListener((net.neoforged.neoforge.registries.RegisterEvent event) ->
                event.register(net.minecraft.client.core.registries.ClientRegistries.ITEM_MODEL_TYPE,
                        ic2.port.client.ObscuratorModel.ID, () -> ic2.port.client.ObscuratorModel.CODEC));
        ic2.port.client.ObscuratorModel.register();
        ic2.port.transport.AdvancedScreen.register();
        ic2.port.energy.StorageScreen.register();
        ic2.port.rotors.RotorClient.register();
        ic2.port.mining.MiningClient.register();
        ic2.port.generation.GeneratorScreen.register();
        ic2.port.automation.AutomationScreen.register();
        ic2.port.crops.CropClient.register();
        ic2.port.handheld.HandheldClient.register();
        ic2.port.reactor.ReactorScreen.register();
        ic2.port.equipment.EquipmentClient.register();
        ic2.port.audio.MachineAudioClient.register();
    }

    private static void registerColors(net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.BlockTintSources event) {
        ic2.port.transport.BoxColors.register((source,block) -> event.register(java.util.List.of(source),block));
    }
}
