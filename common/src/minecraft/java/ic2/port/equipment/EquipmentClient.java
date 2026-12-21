package ic2.port.equipment;

import com.mojang.blaze3d.platform.InputConstants;
import dev.architectury.event.events.client.ClientGuiEvent;
import dev.architectury.event.events.client.ClientTickEvent;
import dev.architectury.event.events.client.ClientTooltipEvent;
import ic2.port.energy.EnergizedItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import dev.architectury.networking.NetworkManager;
import dev.architectury.registry.client.keymappings.KeyMappingRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

public final class EquipmentClient {
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(EquipmentContent.id("controls"));
    private static final KeyMapping ALT = key("alt", InputConstants.KEY_LALT);
    private static final KeyMapping BOOST = key("boost", InputConstants.KEY_LCONTROL);
    private static final KeyMapping MODE = key("mode", InputConstants.KEY_M);
    private static final KeyMapping SIDE = key("side_inventory", InputConstants.KEY_C);
    private static final KeyMapping HUD = key("hud", InputConstants.KEY_X);
    private static Player previous;
    private static int sent = -1;

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.ic2." + name, code, CATEGORY);
    }

    public static void register() {
        for (var key : new KeyMapping[]{ALT, BOOST, MODE, SIDE, HUD}) KeyMappingRegistry.register(key);
        ClientTickEvent.CLIENT_PRE.register(EquipmentClient::update);
        ClientGuiEvent.RENDER_HUD.register(EquipmentHud::render);
        ClientTooltipEvent.ITEM.register((stack, lines, context, flag) -> {
            var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (id.getNamespace().equals("ic2") && NuclearExposure.of(id.getPath()) != null)
                lines.add(Component.translatable("ic2.hud.radioactive").withStyle(ChatFormatting.RED));
            var attachment = JetpackAttachment.cell(stack);
            boolean wind = id.getNamespace().equals("ic2") && id.getPath().equals("wind_meter");
            boolean battery = stack.getItem() instanceof EnergizedItem;
            boolean instrument = wind || id.getNamespace().equals("ic2")
                    && (id.getPath().equals("obscurator") || id.getPath().equals("cropnalyzer"));
            if (attachment == null && !(stack.getItem() instanceof ChargedGear) && !instrument && !battery) return;
            var device = EnergizedItem.device(stack);
            if (wind) {
                lines.add(Component.translatable("ic2.wind_meter.tooltipA"));
                lines.add(Component.translatable("ic2.wind_meter.tooltipB"));
            }
            if ((instrument || battery) && device != null)
                lines.add(Component.literal(HudReadout.charge(EnergizedItem.charge(stack), device.capacity())));
            if (attachment != null) {
                // Old worlds may already contain a generated lore line. Keep custom names and lore intact.
                for (int i = lines.size() - 1; i > 0; i--) {
                    if (lines.get(i).getContents() instanceof TranslatableContents line
                            && line.getKey().equals("ic2.jetpackAttached")) lines.remove(i);
                }
                lines.add(Component.translatable("ic2.jetpackAttached").withStyle(ChatFormatting.YELLOW));
                if (device == attachment)
                    lines.add(Component.literal(HudReadout.charge(EnergizedItem.charge(stack), attachment.capacity())));
            }
            if (device != null && InputConstants.isKeyDown(InputConstants.KEY_LSHIFT))
                lines.add(Component.translatable("ic2.hud.power_tier", device.tier()));
        });
        WrenchOverlay.register();
    }

    private static void update(Minecraft client) {
        var player = client.player;
        if (player != previous) {
            previous = player;
            sent = -1;
        }
        boolean active = player != null && player.isAlive() && !player.isSpectator() && client.isWindowActive()
                && client.gui.screen() == null && client.gui.overlay() == null;
        int keys = active ? ControlInput.pack(ALT.isDown(), BOOST.isDown(), client.options.keyUp.isDown(),
                MODE.isDown(), client.options.keyJump.isDown(), SIDE.isDown(), HUD.isDown()) : 0;
        Controls.clientKeys = keys;
        if (player == null || client.getConnection() == null || sent == keys
                || !NetworkManager.canServerReceive(Controls.Keys.TYPE)) return;
        NetworkManager.sendToServer(new Controls.Keys((byte)keys));
        sent = keys;
    }

    private EquipmentClient() {}
}
