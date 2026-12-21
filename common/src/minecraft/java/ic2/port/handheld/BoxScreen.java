package ic2.port.handheld;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

final class BoxScreen extends HandheldScreen<BoxMenu> {
    private final Identifier panel;

    BoxScreen(BoxMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 166);
        panel = texture(menu.rules == BoxRules.TOOLS ? "guitoolbox" : "guicontainmentbox");
    }
    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("ic2", "textures/gui/" + name + ".png");
    }
    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        g.blit(GuiPipeline.TEXTURED, panel, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
    }
    @Override protected void extractLabels(GuiGraphicsExtractor g) {
        boolean tools = menu.rules == BoxRules.TOOLS;
        if (tools) text(g, 65, 11, 103, title, 0xff000000);
        else title(g);
        for (int i = 0; i < menu.rules.size; i++)
            emptySlotHint(g, i, tools ? "tools" : "containment");
    }
}
