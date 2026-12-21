package ic2.port.transport;

import dev.architectury.networking.NetworkManager;
import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import ic2.port.config.ExperimentalConfig;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;

public final class AdvancedContent {
    private static final List<String> MODULES = List.of("ejector_upgrade", "pulling_upgrade",
            "fluid_ejector_upgrade", "fluid_pulling_upgrade", "advanced_ejector_upgrade", "advanced_pulling_upgrade");
    static RegistrySupplier<MenuType<AdvancedMenu>> menu;

    public static boolean ownsItem(String name) { return MODULES.contains(name); }
    static boolean developer() { return ExperimentalConfig.flag("misc/devUI", System.getProperty("INDEV") != null); }

    /** A value editor sends no item, inventory slot or NBT supplied by the client. */
    record Edit(int menuId, boolean second, int number) implements CustomPacketPayload {
        static final Type<Edit> TYPE = new Type<>(Identifier.fromNamespaceAndPath("ic2", "upgrade_value"));
        @Override public Type<Edit> type() { return TYPE; }
    }

    public static void register() {
        var items = DeferredRegister.create("ic2", Registries.ITEM);
        for (String id : MODULES) {
            var key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("ic2", id));
            items.register(id, () -> new UpgradeItem(new Item.Properties().setId(key), id));
        }
        items.register();
        var menus = DeferredRegister.create("ic2", Registries.MENU);
        menu = menus.register("advanced_upgrade", () -> MenuRegistry.ofExtended(AdvancedMenu::client, ByteBufCodecs.VAR_INT));
        menus.register();
        NetworkManager.registerC2S(Edit.TYPE, StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Edit::menuId,
                ByteBufCodecs.BOOL, Edit::second,
                ByteBufCodecs.VAR_INT, Edit::number, Edit::new), (message, context) -> {
            if (message.number < -1 || message.menuId < 0) return;
            context.queue(() -> {
                if (context.getPlayer() instanceof ServerPlayer player && !player.hasDisconnected()
                        && player.containerMenu instanceof AdvancedMenu active && active.containerId == message.menuId)
                    active.edit(player, message.second, message.number);
            });
        });
    }

    private AdvancedContent() {}
}
