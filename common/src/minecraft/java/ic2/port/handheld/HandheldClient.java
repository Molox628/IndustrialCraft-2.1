package ic2.port.handheld;

import dev.architectury.registry.client.gui.MenuScreenRegistry;
import dev.architectury.event.events.client.ClientTooltipEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;

public final class HandheldClient {
    public static void register() {
        HandheldContent.box.listen(type -> MenuScreenRegistry.registerScreenFactory(type, BoxScreen::new));
        HandheldContent.instrument.listen(type -> MenuScreenRegistry.registerScreenFactory(type, InstrumentScreen::new));
        ClientTooltipEvent.ITEM.register((stack, lines, context, flag) -> {
            var client = Minecraft.getInstance();
            if (!(client.gui.screen() instanceof BoxScreen) || client.player == null
                    || !(client.player.containerMenu instanceof BoxMenu box) || box.rules != BoxRules.TOOLS
                    || !BoxRules.charger(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString())) return;
            boolean allowed = box.slots.get(0).mayPlace(stack);
            lines.add(Component.translatable("ic2.charger.boxable")
                    .withStyle(allowed ? ChatFormatting.GREEN : ChatFormatting.RED));
        });
    }
    private HandheldClient() {}
}
