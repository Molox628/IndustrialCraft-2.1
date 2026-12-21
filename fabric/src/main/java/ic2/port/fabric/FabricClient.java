package ic2.port.fabric;

import ic2.port.client.MachineScreen;
import net.fabricmc.api.ClientModInitializer;

public final class FabricClient implements ClientModInitializer {
    @Override public void onInitializeClient() {
        ic2.port.transport.BoxColors.register(dev.architectury.registry.client.rendering.ColorHandlerRegistry::registerBlockColors);
        ic2.port.client.ClientAssets.register();
        MachineScreen.register();
        ic2.port.client.IndustrialTooltip.register();
        ic2.port.client.CellTooltip.register();
        net.minecraft.core.Registry.register(net.minecraft.client.core.registries.BuiltInClientRegistries.CONDITIONAL_ITEM_MODEL_PROPERTY_TYPE,
                ic2.port.handheld.ToolboxOpen.ID, ic2.port.handheld.ToolboxOpen.CODEC);
        net.minecraft.core.Registry.register(net.minecraft.client.core.registries.BuiltInClientRegistries.RANGE_SELECT_ITEM_MODEL_PROPERTY_TYPE,
                ic2.port.energy.BatteryStage.ID, ic2.port.energy.BatteryStage.CODEC);
        net.minecraft.core.Registry.register(net.minecraft.client.core.registries.BuiltInClientRegistries.CONDITIONAL_ITEM_MODEL_PROPERTY_TYPE,
                ic2.port.equipment.SaberActive.ID, ic2.port.equipment.SaberActive.CODEC);
        net.minecraft.core.Registry.register(net.minecraft.client.core.registries.BuiltInClientRegistries.RANGE_SELECT_ITEM_MODEL_PROPERTY_TYPE,
                ic2.port.transport.UpgradeDirection.ID, ic2.port.transport.UpgradeDirection.CODEC);
        net.minecraft.core.Registry.register(net.minecraft.client.core.registries.BuiltInClientRegistries.ITEM_MODEL_TYPE,
                ic2.port.client.CellWindow.ID, ic2.port.client.CellWindow.CODEC);
        net.minecraft.core.Registry.register(net.minecraft.client.core.registries.BuiltInClientRegistries.ITEM_MODEL_TYPE,
                ic2.port.client.ObscuratorModel.ID, ic2.port.client.ObscuratorModel.CODEC);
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
}
