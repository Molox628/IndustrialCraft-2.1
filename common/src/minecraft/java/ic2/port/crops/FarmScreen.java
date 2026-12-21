package ic2.port.crops;

import ic2.port.client.MachineTank;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

final class FarmScreen extends AbstractContainerScreen<FarmMenu> {
    private static final Identifier COMMON = texture("common"), INFO = texture("infobutton");
    private final Identifier background;

    FarmScreen(FarmMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, menu.layout.height);
        background = texture(menu.layout == FarmLayout.MATRON ? "guicropmatron" : "guicropharvester");
    }
    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("ic2", "textures/gui/" + name + ".png");
    }
    @Override protected void extractLabels(GuiGraphicsExtractor g) {
        g.text(font, title, (imageWidth - font.width(title)) / 2, 6, 0xff404040, false);
    }
    private void region(GuiGraphicsExtractor g, Identifier image, int x, int y, int u, int v, int w, int h) {
        if (h > 0) g.blit(GuiPipeline.TEXTURED, image, leftPos + x, topPos + y, u, v, w, h, 256, 256);
    }
    private void tank(GuiGraphicsExtractor g, int x, String id, int amount) {
        if (amount > 0) {
            MachineTank.drawColumn(g,leftPos+x,topPos+73,24,47,id,amount,FarmLayout.TANK);
        }
        if (isHovering(x, 26, 24, 47, g.mouseX(), g.mouseY())) {
            var reading = Component.literal(amount + " / " + FarmLayout.TANK + " mB");
            g.setComponentTooltipForNextFrame(font, List.of(MachineTank.name(id), reading), g.mouseX(), g.mouseY());
        }
    }
    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        region(g, background, 0, 0, 0, 0, imageWidth, imageHeight);
        int x = menu.layout.boltX, y = menu.layout.boltY;
        int h = Math.clamp(Math.round(13f * menu.energy() / FarmLayout.CAPACITY), 0, 13);
        region(g, COMMON, x - 4, y - 1, 96, 64, 16, 16);
        region(g, COMMON, x, y + 13 - h, 116, 78 - h, 7, h);
        if (isHovering(x - 4, y - 1, 16, 16, g.mouseX(), g.mouseY()))
            g.setTooltipForNextFrame(Component.literal(menu.energy() + " / " + FarmLayout.CAPACITY + " EU"),
                    g.mouseX(), g.mouseY());
        region(g, INFO, 3, 3, 0, 0, 10, 10);
        if (isHovering(3, 3, 10, 10, g.mouseX(), g.mouseY())) {
            var lines = new ArrayList<Component>();
            lines.add(Component.translatable("gui.ic2.compatible_upgrades"));
            for (String id : menu.layout.upgrades) lines.add(Component.translatable("item.ic2." + id));
            g.setComponentTooltipForNextFrame(font, lines, g.mouseX(), g.mouseY());
        }
        if (menu.layout == FarmLayout.MATRON) {
            tank(g, 11, "minecraft:water", menu.water());
            tank(g, 105, "ic2:weed_ex", menu.herbicide());
        }
    }
}
