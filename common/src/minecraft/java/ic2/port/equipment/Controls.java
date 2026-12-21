package ic2.port.equipment;

import dev.architectury.event.events.common.PlayerEvent;
import dev.architectury.networking.NetworkManager;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** The client reports only held keys. No entity id, coordinates, item or action can be supplied. */
public final class Controls {
    record Keys(byte value) implements CustomPacketPayload {
        static final Type<Keys> TYPE = new Type<>(EquipmentContent.id("keys"));
        @Override public Type<Keys> type() { return TYPE; }
    }

    // Only the owning server thread reads and updates these states.
    private static final Map<ServerPlayer, ControlInput.State> STATES = new WeakHashMap<>();
    static int clientKeys;

    static void register() {
        NetworkManager.registerC2S(Keys.TYPE, ByteBufCodecs.BYTE.map(Keys::new, Keys::value), (message, context) -> {
            if (!ControlInput.valid(message.value())) return;
            context.queue(() -> {
                if (!(context.getPlayer() instanceof ServerPlayer player) || player.hasDisconnected() || player.isRemoved()) return;
                state(player).keys = player.isAlive() && !player.isSpectator() ? message.value() : 0;
            });
        });
        PlayerEvent.PLAYER_QUIT.register(STATES::remove);
    }

    static ControlInput.State state(ServerPlayer player) {
        return STATES.computeIfAbsent(player, ignored -> new ControlInput.State());
    }

    static boolean toggle(ItemStack stack, boolean pressed) {
        var data = stack.get(DataComponents.CUSTOM_DATA);
        int timer = data == null ? 0 : data.copyTag().getIntOr("toggleTimer", 0);
        if (timer == 0 && !pressed) return false;
        var next = ControlInput.Toggle.tick(timer, pressed);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            if (next.remaining() == 0) tag.remove("toggleTimer");
            else tag.putByte("toggleTimer", (byte) next.remaining());
        });
        return next.changed();
    }

    private static int keys(Player player) {
        if (player instanceof ServerPlayer server) return state(server).keys;
        return player.level().isClientSide() ? clientKeys : 0;
    }

    public static boolean alt(Player player) { return ControlInput.ALT.down(keys(player)); }
    public static boolean boost(Player player) { return ControlInput.BOOST.down(keys(player)); }
    public static boolean mode(Player player) { return ControlInput.MODE.down(keys(player)); }
    public static boolean sideInventory(Player player) { return ControlInput.SIDE_INVENTORY.down(keys(player)); }
    public static boolean hud(Player player) { return ControlInput.HUD.down(keys(player)); }
    public static boolean jump(Player player) { return ControlInput.JUMP.down(keys(player)); }
    public static boolean forward(Player player) { return ControlInput.FORWARD.down(keys(player)); }

    private Controls() {}
}
