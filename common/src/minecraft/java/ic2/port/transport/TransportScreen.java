package ic2.port.transport;

import dev.architectury.registry.client.gui.MenuScreenRegistry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import ic2.port.client.IndustrialScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

/** Dynamic IC2 panels and the dedicated two-bank buffer image use the same inventory order as 1.12.2. */
final class TransportScreen extends IndustrialScreen<TransportMenu> {
    private static final int INK = 0xff404040;
    private static final Identifier COMMON = texture("common");
    private static final Identifier LARGE = texture("guiitembuffer");
    private static final Identifier HELP = texture("infobutton");
    private final String name;
    private final boolean tank, large;
    private final List<Component> upgrades = new ArrayList<>();
    private Button page;

    static void register() {
        PipeCoverRenderer.register();
        WiringTooltip.register();
        ic2.port.energy.WireRenderer.register();
        TransportMenu.type.listen(type -> MenuScreenRegistry.registerScreenFactory(type, TransportScreen::new));
    }

    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("ic2","textures/gui/"+name+".png");
    }

    private TransportScreen(TransportMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, menu.layout.width(), menu.layout.height());
        name = menu.layout.name();
        large = name.equals("item_buffer");
        tank = TransportContent.TANKS.containsKey(name);
        if (!menu.layout.auxiliary() && (large || name.equals("item_buffer_2") || name.equals("tank"))) {
            upgrades.add(TankItem.label("upgrades"));
            if (tank) {
                upgrades.add(Component.translatable("item.ic2.fluid_pulling_upgrade"));
                upgrades.add(Component.translatable("item.ic2.fluid_ejector_upgrade"));
            } else {
                upgrades.add(Component.translatable("item.ic2.ejector_upgrade"));
                upgrades.add(Component.translatable("item.ic2.advanced_ejector_upgrade"));
                if (!large) {
                    upgrades.add(Component.translatable("item.ic2.pulling_upgrade"));
                    upgrades.add(Component.translatable("item.ic2.advanced_pulling_upgrade"));
                }
            }
        }
    }

    @Override protected void init() {
        super.init();
        boolean back = menu.layout.auxiliary();
        page = addRenderableWidget(Button.builder(Component.literal(back ? "<" : ">"), ignored -> {
            if (minecraft.gameMode != null && menu.getCarried().isEmpty())
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId,0);
        }).bounds(leftPos+(back ? 5 : 12),topPos+(back ? 3 : 35),14,13).build());
        page.setTooltip(Tooltip.create(back ? Component.translatable("gui.back")
                : TankItem.label(tank ? "cells" : "recovery")));
        refresh();
    }

    private void refresh() {
        page.setVisible(menu.showSupplement());
        page.active = menu.getCarried().isEmpty() && minecraft.player != null && !minecraft.player.isSpectator();
    }

    @Override protected void containerTick() { super.containerTick(); refresh(); }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {
        int width = imageWidth - (menu.layout.auxiliary() ? 42 : upgrades.isEmpty() ? 12 : 52);
        String text = title.getString();
        if (font.width(text) > width) text = font.plainSubstrByWidth(text,width-font.width("…")) + "…";
        g.text(font,text,(imageWidth-font.width(text))/2,6,INK,false);
        if (!large) g.text(font,playerInventoryTitle,(imageWidth-160)/2,imageHeight-93,INK,false);
        if (tank && menu.layout.auxiliary()) {
            g.text(font,"→",84,23,INK,false);
            g.text(font,"→",84,53,INK,false);
        }
    }

    private void blit(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED,COMMON,leftPos+x,topPos+y,u,v,w,h,256,256);
    }

    private void drawFluid(GuiGraphicsExtractor g) {
        blit(g,79,35,8,160,18,18);
        var id = menu.fluid();
        if (menu.amount() > 0) TankSprites.draw(g,id,menu.amount(),leftPos+80,topPos+36,16,16);
        if (isHovering(79,35,18,18,g.mouseX(),g.mouseY())) {
            var lines = TankItem.describe(id,menu.amount(),TransportContent.TANKS.get(name));
            g.setComponentTooltipForNextFrame(font,lines,g.mouseX(),g.mouseY());
        }
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        if (large) {
            g.blit(GuiPipeline.TEXTURED,LARGE,leftPos,topPos,0,0,imageWidth,imageHeight,256,256);
        } else {
            for (int y = -16; y < imageHeight+16;) {
                int h = y == imageHeight-16 ? 32 : Math.min(32,imageHeight-16-y);
                int v = y < 0 ? 0 : y == imageHeight-16 ? 64 : 32;
                for (int x = -16; x < imageWidth+16;) {
                    int w = x == imageWidth-16 ? 32 : Math.min(32,imageWidth-16-x);
                    int u = x < 0 ? 0 : x == imageWidth-16 ? 64 : 32;
                    blit(g,x,y,u,v,w,h);
                    x += w;
                }
                y += h;
            }
            for (var slot : menu.slots) blit(g,slot.x-1,slot.y-1,103,7,18,18);
            if (tank) drawFluid(g);
        }
        if (!upgrades.isEmpty()) {
            g.blit(GuiPipeline.TEXTURED,HELP,leftPos+3,topPos+3,0,0,10,10,256,256);
            if (isHovering(0,0,13,13,g.mouseX(),g.mouseY()))
                g.setComponentTooltipForNextFrame(font,upgrades,g.mouseX(),g.mouseY());
        }
        if (isHovering(20,4,imageWidth-40,12,g.mouseX(),g.mouseY()) && font.width(title) > imageWidth-52)
            g.setTooltipForNextFrame(title,g.mouseX(),g.mouseY());
    }
}
