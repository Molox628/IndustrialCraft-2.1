package ic2.port.handheld;

import dev.architectury.registry.menu.ExtendedMenuDataProvider;
import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import ic2.port.EnergyNetwork;
import ic2.port.audio.AudioContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

public final class HandheldContent {
    static RegistrySupplier<MenuType<BoxMenu>> box;
    static RegistrySupplier<MenuType<InstrumentMenu>> instrument;

    public static void register() {
        var menus = DeferredRegister.create("ic2", Registries.MENU);
        box = menus.register("portable_box", () -> MenuRegistry.ofExtended(
                (id, player, code) -> new BoxMenu(id, player, code, null), ByteBufCodecs.VAR_INT));
        instrument = menus.register("instrument", () -> MenuRegistry.ofExtended(
                (id, player, code) -> new InstrumentMenu(id, player, code, null, null), ByteBufCodecs.VAR_INT));
        menus.register();
    }

    @FunctionalInterface
    public interface Factory {
        HeldMenu create(int id, Inventory inventory, int code, ItemStack tool);
    }
    /** The slot is captured from the opening hand, including when both hands hold the same item type. */
    public static void open(ServerPlayer player, InteractionHand hand, boolean alternate, Factory factory) {
        var tool = player.getItemInHand(hand);
        int slot = hand == InteractionHand.MAIN_HAND ? player.getInventory().getSelectedSlot() : 40;
        int code = slot | (alternate ? 64 : 0);
        if (player.isSpectator() || !player.isAlive() || tool.getCount() != 1) return;
        MenuRegistry.openExtendedMenu(player, new ExtendedMenuDataProvider<Integer>() {
            @Override public Component getDisplayName() { return tool.getHoverName(); }
            @Override public Integer getExtraData(ServerPlayer viewer) { return code; }
            @Override public StreamCodec<? super RegistryFriendlyByteBuf, Integer> getExtraDataCodec() {
                return ByteBufCodecs.VAR_INT;
            }
            @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player viewer) {
                if (viewer != player || inventory != player.getInventory() || viewer.getItemInHand(hand) != tool
                        || inventory.getItem(slot) != tool) return null;
                return factory.create(id, inventory, code, tool);
            }
        });
    }
    public static void openBox(ServerPlayer player, InteractionHand hand, boolean shielded) {
        open(player, hand, shielded, BoxMenu::open);
    }

    public static void scan(ServerPlayer player, InteractionHand hand, int radius) {
        AudioContent.play(player.level(), player.blockPosition(), "Tools/ODScanner.ogg");
        open(player, hand, false, (id, inventory, code, tool) -> {
            var menu = new InstrumentMenu(id, inventory, code, tool, null);
            menu.found(OreScanner.scan(player.level(), player.blockPosition(), radius));
            return menu;
        });
    }

    public static void measure(ServerPlayer player, InteractionHand hand, BlockPos pos) {
        var target = new MeterTarget(player.level(), pos.immutable());
        var tool = player.getItemInHand(hand);
        var previous = player.containerMenu;
        if (!target.valid(player)) return;
        // Resolve through the actual ticking network. This also covers reactor chambers and external endpoints.
        EnergyNetwork.measure(player.level(), player, pos, sample -> {
            if (!target.valid(player) || player.getItemInHand(hand) != tool || player.containerMenu != previous) return;
            if (sample == null) {
                player.sendOverlayMessage(Component.translatable("gui.ic2.meter.missing"));
                return;
            }
            open(player, hand, true, (id, inventory, code, item) -> {
                var menu = new InstrumentMenu(id, inventory, code, item, target);
                menu.meter.sample(sample);
                return menu;
            });
        });
    }

    private HandheldContent() {}
}
