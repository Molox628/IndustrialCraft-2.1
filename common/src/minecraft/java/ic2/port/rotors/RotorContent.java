package ic2.port.rotors;

import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

public final class RotorContent {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create("ic2", Registries.BLOCK);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create("ic2", Registries.ITEM);
    private static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create("ic2", Registries.BLOCK_ENTITY_TYPE);
    static RegistrySupplier<BlockEntityType<RotorEntity>> machine;
    static Supplier<Block> wind, water;

    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("ic2", path); }
    private static Item.Properties properties(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name)));
    }
    private static Supplier<Block> gearbox(String name) {
        var block = BLOCKS.<Block>register(name, () -> new RotorBlock(BlockBehaviour.Properties.of()
                .setId(ResourceKey.create(Registries.BLOCK, id(name))).strength(2f, 10f)
                .sound(BlockSoundSets.METAL).pushReaction(PushReaction.IMMOVEABLE)));
        ITEMS.register(name, () -> new BlockItem(block.get(), properties(name).useBlockDescriptionPrefix()));
        return block;
    }
    public static void register() {
        wind = gearbox("wind_kinetic_generator");
        water = gearbox("water_kinetic_generator");
        machine = TYPES.register("rotor_gearbox", () -> new BlockEntityType<>(RotorEntity::new, Set.of(wind.get(), water.get())));
        for (Rotor rotor : Rotor.values()) {
            ITEMS.register(rotor.item(), () -> new RotorItem(rotor));
            ITEMS.register(rotor.blade(), () -> new Item(properties(rotor.blade())));
        }
        BLOCKS.register();
        ITEMS.register();
        TYPES.register();
        RotorMenu.register();
    }
    static final class RotorItem extends Item implements ic2.port.equipment.NoVanillaRepair {
        final Rotor rotor;
        RotorItem(Rotor rotor) {
            super(RotorContent.properties(rotor.item()).durability(rotor.durability));
            this.rotor = rotor;
        }
        @Override public boolean isBarVisible(ItemStack stack) { return true; }
        @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                              Consumer<Component> tooltip, TooltipFlag flag) {
            tooltip.accept(Component.translatable("rotor.ic2.wind.info", rotor.min, rotor.max));
            tooltip.accept(Component.literal("Ø " + rotor.diameter + " · " + (int)(rotor.efficiency * 100)
                    + "% · " + (rotor.durability - stack.getDamageValue()) + " / " + rotor.durability));
        }
    }
    private RotorContent() {}
}
