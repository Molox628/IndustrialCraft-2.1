package ic2.port.transport;

import dev.architectury.event.events.client.ClientTooltipEvent;
import ic2.port.energy.Cable;
import java.math.BigDecimal;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;

/** Cable loss is stored as milli-EU. Keep the original 0.00# precision, including glass fibre. */
final class WiringTooltip {
    static void register() {
        ClientTooltipEvent.ITEM.register((stack,lines,context,flag) -> {
            var key = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (!key.getNamespace().equals("ic2")) return;
            String name = key.getPath();
            var cable = Cable.TYPES.get(name);
            if (cable != null) {
                var material = cable.material();
                String loss = BigDecimal.valueOf(material.loss,3).setScale(material.loss % 10 == 0 ? 2 : 3).toPlainString();
                lines.add(Component.translatable("tooltip.ic2.cable_rating",material.capacity));
                lines.add(Component.translatable("tooltip.ic2.cable_loss",loss));
            } else if (stack.getItem() instanceof BlockItem item && item.getBlock() instanceof TransportContent.Pipe pipe) {
                lines.add(Component.translatable("tooltip.ic2.pipe_rate",pipe.rate).withStyle(ChatFormatting.WHITE));
                lines.add(Component.translatable("tooltip.ic2.pipe_capacity",pipe.rate).withStyle(ChatFormatting.WHITE));
                lines.add(Component.translatable("tooltip.ic2.pipe_wrench"));
            } else if (name.equals("crowbar")) {
                lines.add(1, Minecraft.getInstance().options.keyUse.getTranslatedKeyMessage().copy().append(":"));
                lines.add(2, Component.translatable("tooltip.ic2.crowbar"));
            } else if (name.equals("pump_lv_cover") || name.equals("pump_mv_cover")) {
                lines.add(Component.translatable("tooltip.ic2.pump_cover",name.equals("pump_lv_cover") ? 640 : 2560));
            }
        });
    }
    private WiringTooltip() {}
}
