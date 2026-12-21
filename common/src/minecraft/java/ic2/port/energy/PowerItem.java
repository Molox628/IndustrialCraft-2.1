package ic2.port.energy;

import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;

/** The tooltip reads only stored EU on the item, never a live block entity. */
public final class PowerItem extends BlockItem {
    private final StorageLayout layout;
    public static PowerItem batBox(Block block, Properties properties) {
        // Same electrical ratings as its pad. The BatBox itself uses the shared machine menu.
        return new PowerItem(block, properties, StorageLayout.CHARGEPAD_BATBOX);
    }

    public PowerItem(Block block, Properties properties, StorageLayout layout) {
        super(block, properties);
        this.layout = layout;
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                           Consumer<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, display, tooltip, flag);
        if (layout.transformer) {
            tooltip.accept(Component.translatable("ic2.item.transformer.ratings", layout.packet(), 4 * layout.packet()));
        } else {
            tooltip.accept(Component.translatable("ic2.hud.power_tier", layout.tier));
            tooltip.accept(Component.translatable("ic2.item.storage.ratings", layout.packet(), layout.capacity));
            tooltip.accept(Component.translatable("ic2.item.storage.stored", StorageSlots.retained(stack, layout.capacity)));
        }
    }
}
