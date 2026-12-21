package ic2.port.transport;

import dev.architectury.event.events.client.ClientTooltipEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;

/** The five passive modules are ordinary items registered by the machine,
 * progression and legacy device modules. Keep their registrations unchanged. */
final class UpgradeTooltip {
    static void register() {
        ClientTooltipEvent.ITEM.register((stack, lines, context, flag) -> {
            if (lines.isEmpty() || stack.isEmpty() || stack.getItem() instanceof UpgradeItem) return;
            var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (!id.getNamespace().equals("ic2") || !id.getPath().endsWith("_upgrade")) return;
            int index = 1; // Immediately below the item name, before vanilla advanced metadata.
            for (var line : UpgradeHints.passive(id.getPath(), stack.getCount())) {
                var key = "ic2.tooltip.upgrade." + line.key();
                lines.add(index++, line.value() == null ? Component.translatable(key)
                        : Component.translatable(key, line.value()));
            }
        });
    }

    private UpgradeTooltip() {}
}
