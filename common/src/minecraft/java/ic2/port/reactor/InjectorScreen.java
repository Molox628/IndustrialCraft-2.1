package ic2.port.reactor;

import ic2.port.client.IndustrialScreen;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

import static ic2.port.reactor.CoolantInjector.CAPACITY;

/** The two 1.12.2 rci XML panels have identical dimensions and controls. */
final class InjectorScreen extends IndustrialScreen<InjectorMenu> {
    private static final Identifier COMMON = Identifier.fromNamespaceAndPath("ic2", "textures/gui/common.png");
    private static final Identifier HELP = Identifier.fromNamespaceAndPath("ic2", "textures/gui/infobutton.png");
    private static final int INK = 0xff404040;
    private final List<Component> upgrades = List.of(Component.translatable("gui.ic2.transport.upgrades"),
            Component.translatable("item.ic2.pulling_upgrade"), Component.translatable("item.ic2.advanced_pulling_upgrade"));

    InjectorScreen(InjectorMenu menu, Inventory player, Component title) {
        super(menu, player, title, 176, 166);
    }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {
        String text = title.getString();
        if (font.width(text) > 124) text = font.plainSubstrByWidth(text, 124 - font.width("…")) + "…";
        g.text(font, text, (imageWidth - font.width(text)) / 2, 6, INK, false);
        g.text(font, playerInventoryTitle, 8, 73, INK, false);
    }

    private void area(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, COMMON, leftPos + x, topPos + y, u, v, w, h, 256, 256);
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        for (int y = -16; y < imageHeight + 16;) {
            int h = y == imageHeight - 16 ? 32 : Math.min(32, imageHeight - 16 - y);
            int v = y < 0 ? 0 : y == imageHeight - 16 ? 64 : 32;
            for (int x = -16; x < imageWidth + 16;) {
                int w = x == imageWidth - 16 ? 32 : Math.min(32, imageWidth - 16 - x);
                int u = x < 0 ? 0 : x == imageWidth - 16 ? 64 : 32;
                area(g, x, y, u, v, w, h);
                x += w;
            }
            y += h;
        }
        for (var slot : menu.slots) area(g, slot.x - 1, slot.y - 1, 103, 7, 18, 18);
        area(g, 3, 54, 96, 64, 16, 16);
        int filled = 13 * menu.eu() / CAPACITY;
        if (filled > 0) area(g, 7, 68 - filled, 116, 78 - filled, 7, filled);
        if (isHovering(3, 54, 16, 16, g.mouseX(), g.mouseY()))
            g.setTooltipForNextFrame(Component.literal(menu.eu() + " / " + CAPACITY + " EU"), g.mouseX(), g.mouseY());
        g.blit(GuiPipeline.TEXTURED, HELP, leftPos + 3, topPos + 3, 0, 0, 10, 10, 256, 256);
        if (isHovering(0, 0, 13, 13, g.mouseX(), g.mouseY()))
            g.setComponentTooltipForNextFrame(font, upgrades, g.mouseX(), g.mouseY());
        if (isHovering(20, 4, 136, 12, g.mouseX(), g.mouseY()) && font.width(title) > 124)
            g.setTooltipForNextFrame(title, g.mouseX(), g.mouseY());
    }
}
