package ic2.port.reactor;

import ic2.port.equipment.NuclearExposure;
import ic2.port.materials.Radiation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import java.util.function.Consumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;

import dev.architectury.registry.registries.DeferredRegister;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

/** Architectury factories shared by both loaders. Type suppliers resolve after block registration. */
public final class ReactorContent {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create("ic2", Registries.BLOCK);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create("ic2", Registries.ITEM);
    private static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create("ic2", Registries.BLOCK_ENTITY_TYPE);
    private static final Map<ReactorPart, Supplier<Item>> PARTS = new EnumMap<>(ReactorPart.class);
    private static final Set<String> NAMES = new HashSet<>(Set.of("coolant_cell", "hot_coolant_cell", "heat_conductor"));
    static {
        Arrays.stream(ReactorPart.values()).map(ReactorPart::id).forEach(NAMES::add);
    }

    public static boolean ownsItem(String name) {
        return NAMES.contains(name);
    }

    static Supplier<Block> core, chamber, vessel, hatch, redstone, port, exchanger, rsh, lzh;
    static Supplier<BlockEntityType<ReactorEntity>> reactorType;
    static Supplier<BlockEntityType<HeatExchangerEntity>> exchangerType;
    static Supplier<BlockEntityType<ReactorPortEntity>> portType;
    static Supplier<BlockEntityType<ReactorAccessEntity>> accessType;
    static Supplier<BlockEntityType<CoolantInjectorEntity>> injectorType;
    static Supplier<Item> coldCell, hotCell, conductor;

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("ic2", path);
    }

    private static Item.Properties properties(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name)));
    }

    private static Supplier<Block> block(String name, ReactorBlock.Role role) {
        boolean shielding=switch(role) { case VESSEL, HATCH, REDSTONE, PORT -> true; default -> false; };
        var block = BLOCKS.<Block>register(name, () -> ReactorBlock.create(role, BlockBehaviour.Properties.of()
                .setId(ResourceKey.create(Registries.BLOCK, id(name)))
                .strength(shielding ? 40 : 2,shielding ? 90 : 10).pushReaction(PushReaction.IMMOVEABLE)));
        ITEMS.register(name, () -> new BlockItem(block.get(), properties(name).useBlockDescriptionPrefix()));
        return block;
    }

    public static void register() {
        core = block("nuclear_reactor", ReactorBlock.Role.CORE);
        chamber = block("reactor_chamber", ReactorBlock.Role.CHAMBER);
        vessel = block("reactor_vessel", ReactorBlock.Role.VESSEL);
        hatch = block("reactor_access_hatch", ReactorBlock.Role.HATCH);
        redstone = block("reactor_redstone_port", ReactorBlock.Role.REDSTONE);
        port = block("reactor_fluid_port", ReactorBlock.Role.PORT);
        exchanger = block("liquid_heat_exchanger", ReactorBlock.Role.EXCHANGER);
        rsh = block("rci_rsh", ReactorBlock.Role.INJECTOR);
        lzh = block("rci_lzh", ReactorBlock.Role.INJECTOR);
        for (var part : ReactorPart.values()) {
            PARTS.put(part, ITEMS.register(part.id(), () -> new PartItem(part)));
        }
        coldCell = ITEMS.register("coolant_cell", () -> new Item(properties("coolant_cell")));
        hotCell = ITEMS.register("hot_coolant_cell", () -> new Item(properties("hot_coolant_cell")));
        conductor = ITEMS.register("heat_conductor", () -> new Item(properties("heat_conductor")));

        reactorType = TYPES.register("nuclear_reactor", () -> new BlockEntityType<>(ReactorEntity::new, Set.of(core.get())));
        exchangerType = TYPES.register("liquid_heat_exchanger",
                () -> new BlockEntityType<>(HeatExchangerEntity::new, Set.of(exchanger.get())));
        injectorType = TYPES.register("reactor_injector",
                () -> new BlockEntityType<>(CoolantInjectorEntity::new, Set.of(rsh.get(), lzh.get())));
        accessType = TYPES.register("reactor_access",
                () -> new BlockEntityType<>(ReactorAccessEntity::new, Set.of(chamber.get(),hatch.get())));
        portType = TYPES.register("reactor_fluid_port",
                () -> new BlockEntityType<>(ReactorPortEntity::new, Set.of(port.get())));
        BLOCKS.register();
        ITEMS.register();
        TYPES.register();
        ReactorMenu.register();
        InjectorMenu.register();
    }

    static Item emptyCell() {
        return BuiltInRegistries.ITEM.getOptional(id("fluid_cell")).orElseThrow();
    }

    static ItemStack stack(ReactorPart part) {
        return new ItemStack(PARTS.get(part).get());
    }

    static final class PartItem extends Item implements ic2.port.equipment.NoVanillaRepair {
        final ReactorPart part;
        private final NuclearExposure exposure;
        PartItem(ReactorPart part) {
            super(part.capacity > 0 ? ReactorContent.properties(part.id()).durability(part.capacity)
                    : ReactorContent.properties(part.id()));
            this.part = part;
            exposure = NuclearExposure.of(part.id());
        }
        @Override public boolean isBarVisible(ItemStack stack) { return part.capacity > 0; }
        private double fraction(ItemStack stack) {
            if (part.capacity <= 0) return 0;
            double used = (double)stack.getDamageValue() / part.capacity;
            return part.kind == ReactorPart.Kind.BREEDER ? used : 1 - used;
        }
        @Override public int getBarWidth(ItemStack stack) { return (int)Math.round(13 * fraction(stack)); }
        @Override public int getBarColor(ItemStack stack) {
            return net.minecraft.util.Mth.hsvToRgb((float)fraction(stack) / 3, 1, 1);
        }
        @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                              Consumer<Component> tooltip, TooltipFlag flag) {
            if (part.capacity <= 0) return;
            int used = stack.getDamageValue();
            tooltip.accept(Component.translatable("ic2.reactoritem.durability")
                    .append(" " + (part.capacity - used) + "/" + part.capacity));
            if (used > 0 && (part.kind == ReactorPart.Kind.CELL || part.kind == ReactorPart.Kind.VENT
                    || part.kind == ReactorPart.Kind.EXCHANGER)) {
                tooltip.accept(Component.translatable("ic2.reactoritem.heatwarning.line1"));
                tooltip.accept(Component.translatable("ic2.reactoritem.heatwarning.line2"));
            }
        }
        @Override public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, EquipmentSlot slot) {
            Radiation.expose(owner, exposure);
        }
    }

    private ReactorContent() {}
}
