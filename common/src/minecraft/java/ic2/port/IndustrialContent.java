package ic2.port;

import dev.architectury.event.events.common.TickEvent;
import dev.architectury.platform.Platform;
import dev.architectury.registry.fuel.FuelRegistry;
import dev.architectury.registry.registries.RegistrarManager;
import net.minecraft.world.item.Items;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import ic2.port.config.ExperimentalConfig;
import ic2.port.logic.Machine;
import java.util.ArrayList;
import java.util.stream.Collectors;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

public final class IndustrialContent {
    public static final String MOD = "ic2";
    static RegistrySupplier<BlockEntityType<MachineEntity>> machines;
    static Identifier id(String name) { return Identifier.fromNamespaceAndPath(MOD, name); }
    static Item.Properties properties(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name)));
    }

    public static void register() {
        ExperimentalConfig.load(Platform.getConfigFolder());
        ic2.port.config.RecipeSettings.register();
        var blocks = DeferredRegister.create(MOD, Registries.BLOCK);
        var items = DeferredRegister.create(MOD, Registries.ITEM);
        var types = DeferredRegister.create(MOD, Registries.BLOCK_ENTITY_TYPE);
        var machineBlocks = new ArrayList<RegistrySupplier<MachineBlock>>();
        for (String name : Machine.ids()) {
            var block = blocks.register(name, () -> MachineBlock.create(name, BlockBehaviour.Properties.of()
                    .setId(ResourceKey.create(Registries.BLOCK, id(name)))
                    .strength(name.equals("iron_furnace") ? 5 : 2,10).pushReaction(PushReaction.IMMOVEABLE)));
            machineBlocks.add(block);
            items.register(name, () -> name.equals("batbox")
                    ? ic2.port.energy.PowerItem.batBox(block.get(), properties(name).useBlockDescriptionPrefix())
                    : new BlockItem(block.get(), properties(name).useBlockDescriptionPrefix()));
        }
        var emptyCell = items.register("fluid_cell", () -> new Item(properties("fluid_cell")));
        for (String name : Machine.items()) {
            if (name.equals("fluid_cell")) continue;
            if (name.equals("lava_cell")) {
                items.register(name, () -> new Item(properties(name).craftRemainder(emptyCell.get())));
                continue;
            }
            if (ic2.port.transport.AdvancedContent.ownsItem(name)) continue;
            if (name.equals("tool_box") || name.equals("iron_fence")) continue;
            if (ic2.port.reactor.ReactorContent.ownsItem(name) || ic2.port.equipment.EquipmentContent.ownsItem(name)) continue;
            items.register(name, () -> name.equals("filled_tin_can")
                    ? new CannedFood(properties(name)) : ic2.port.materials.Radiation.material(name, properties(name)));
        }
        machines = types.register("machine", () -> new BlockEntityType<>(MachineEntity::new,
                machineBlocks.stream().map(entry -> (Block)entry.get()).collect(Collectors.toUnmodifiableSet())));
        blocks.register();
        items.register();
        types.register();
        ic2.port.energy.EnergyContent.register();
        ic2.port.reactor.ReactorContent.register();
        RubberContent.register();
        ic2.port.audio.AudioContent.register();
        ic2.port.automation.AutomationContent.register();
        ic2.port.rotors.RotorContent.register();
        ic2.port.rotors.WorldContent.register();
        ic2.port.processing.ProcessingContent.register();
        ic2.port.devices.DeviceContent.register();
        ic2.port.steam.SteamContent.register();
        ic2.port.mining.MiningContent.register();
        ic2.port.matter.MatterContent.register();
        ic2.port.crops.CropContent.register();
        ic2.port.handheld.HandheldContent.register();
        ic2.port.transport.TransportContent.register();
        ic2.port.equipment.EquipmentContent.register();
        ic2.port.generation.GeneratorContent.register();
        ic2.port.materials.MaterialContent.register();
        ic2.port.legacydevices.LegacyContent.register();
        ic2.port.materials.Progression.register();
        ic2.port.boats.BoatContent.register();
        ic2.port.dynamite.DynamiteContent.register();
        MachineMenu.register();
        ic2.port.fluids.FluidContent.register();
        ic2.port.transport.AdvancedContent.register();
        IndustrialTab.register();
        // Forge 1.12 also made these available in ordinary furnaces at the unscaled burn time.
        var registry = RegistrarManager.get(MOD).get(Registries.ITEM);
        for (String name : java.util.List.of("coke","scrap","scrap_box","rubber_sapling","rubber_wood",
                "wood_scaffold","reinforced_wood_scaffold","lava_cell")) {
            int value = name.equals("lava_cell") ? 20_000 : Machine.fuelTime("ic2:" + name);
            if (value > 0) registry.listen(id(name), item -> FuelRegistry.register(value,item));
        }
        FuelRegistry.register(50,Items.SUGAR_CANE,Items.CACTUS);
        TickEvent.SERVER_POST.register(EnergyNetwork::finishTick);
    }

    private IndustrialContent() {}
}
