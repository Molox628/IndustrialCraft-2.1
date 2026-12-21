package ic2.port.handheld;

import ic2.port.client.IndustrialScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Keep the player's font. Long translations fit into their panel and remain readable at full size on hover. */
public abstract class HandheldScreen<M extends HeldMenu> extends IndustrialScreen<M> {
    protected HandheldScreen(M menu, Inventory player, Component title, int width, int height) {
        super(menu, player, title, width, height);
    }

    protected final void hint(GuiGraphicsExtractor g, int x, int y, int w, int h, Component label) {
        if (isHovering(x, y, w, h, g.mouseX(), g.mouseY()))
            g.setTooltipForNextFrame(label, g.mouseX(), g.mouseY());
    }

    protected final void emptySlotHint(GuiGraphicsExtractor g, int index, String key) {
        var slot = menu.getSlot(index);
        if (!slot.hasItem()) hint(g, slot.x, slot.y, 16, 16, Component.translatable("gui.ic2.held." + key));
    }

    protected final void text(GuiGraphicsExtractor g, int x, int y, int max, Component label, int color) {
        int width = font.width(label);
        if (width > max) hint(g, x, y, max, font.lineHeight, label);
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        if (width > max) g.pose().scale((float)max / width, 1);
        g.text(font, label, 0, 0, color, false);
        g.pose().popMatrix();
    }

    protected final void title(GuiGraphicsExtractor g) {
        text(g, (imageWidth - Math.min(font.width(title), 160)) / 2, 6, 160, title, 0xff404040);
    }
}
