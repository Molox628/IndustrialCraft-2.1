package ic2.port.reactor;

import dev.architectury.registry.client.gui.MenuScreenRegistry;
import ic2.port.client.GaugeRenderer;
import ic2.port.client.MachineTank;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

import static ic2.port.reactor.ReactorLayout.*;
import static ic2.port.reactor.ReactorMenu.*;

/** GuiNuclearReactor geometry, tank frames and original heat strip. */
public final class ReactorScreen extends AbstractContainerScreen<ReactorMenu> {
    private static final Identifier ELECTRIC = texture("guinuclearreactor");
    private static final Identifier FLUID = texture("guinuclearreactorfluid");
    private static final Identifier COMMON = texture("common");

    public static void register() {
        InjectorMenu.type.listen(type -> MenuScreenRegistry.registerScreenFactory(type, InjectorScreen::new));
        ReactorMenu.type.listen(type -> MenuScreenRegistry.registerScreenFactory(type, ReactorScreen::new));
    }

    private ReactorScreen(ReactorMenu menu, Inventory player, Component title) {
        super(menu,player,title,212,243);
    }

    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("ic2","textures/gui/"+name+".png");
    }

    private void region(GuiGraphicsExtractor g, Identifier texture, int x, int y, int u, int v, int w, int h) {
        if (w > 0 && h > 0) g.blit(GuiPipeline.TEXTURED,texture,leftPos+x,topPos+y,u,v,w,h,256,256);
    }

    private boolean over(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        // GuiElement.contains includes both endpoints, without the vanilla slot hit margin.
        int mx=g.mouseX()-leftPos, my=g.mouseY()-topPos;
        return x<=mx && mx<=x+width && y<=my && my<=y+height;
    }

    private void tip(GuiGraphicsExtractor g, int x, int y, int width, int height, Component text) {
        if (over(g,x,y,width,height))
            g.setTooltipForNextFrame(text,g.mouseX(),g.mouseY());
    }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {
        String name = title.getString();
        if (font.width(name) > 192) name = font.plainSubstrByWidth(name,184) + "…";
        g.text(font,name,(imageWidth-font.width(name))/2,6,0xff404040,false);
    }

    private void tank(GuiGraphicsExtractor g, boolean hot) {
        int x = hot ? 190 : 10;
        int volume = menu.value(hot ? OUTPUT : INPUT);
        boolean water=menu.value(hot ? HOT_WATER : WATER)!=0;
        String id=water ? (hot ? CoolantCircuit.HOT_WATER : CoolantCircuit.WATER)
                : hot ? CoolantCircuit.HOT : CoolantCircuit.COLD;
        MachineTank.drawColumn(g,leftPos+x,topPos+101,12,47,id,volume,10000);
        // The filled borderless gauge uses the whole scale overlay. Mirror only the inlet scale.
        int u = volume == 0 ? 74 : 38;
        int pad = volume == 0 ? 0 : 4;
        int end = u+12+2*pad;
        g.blit(COMMON,leftPos+x-pad,topPos+54-pad,leftPos+x+12+pad,topPos+101+pad,
                (hot ? u : end)/256f,(hot ? end : u)/256f,(104-pad)/256f,(151+pad)/256f);
        tip(g,x,54,12,47,volume == 0 ? Component.translatable("gui.ic2.canner.empty")
                : MachineTank.name(id).copy().append(": "+volume+" ").append(Component.translatable("gui.ic2.millibucket")));
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        boolean fluid = menu.fluid();
        region(g,fluid ? FLUID : ELECTRIC,0,0,0,0,imageWidth,imageHeight);
        if (fluid) {
            tank(g,false);
            tank(g,true);
            // The original's seven extra row draws all had width zero. Only its main gauge is visible.
        } else {
            for (int slot=0; slot<GRID; slot++)
                if (slot%STRIDE >= menu.columns()) region(g,ELECTRIC,x(slot),y(slot),213,1,16,16);
            for (int slot=COLD_INPUT; slot<SIZE; slot++)
                if (menu.reactorSlot(slot).hasItem()) region(g,COMMON,x(slot)-1,y(slot)-1,103,7,18,18);
        }
        int heat = menu.value(HEAT), limit = menu.value(LIMIT);
        GaugeRenderer.fill(g,ELECTRIC,leftPos+7,topPos+136,0,243,100,13,heat,limit,false);
        if (over(g,6,135,102,15)) {
            String fraction = String.format("%.2f%%",heatPercent(heat,limit));
            g.setTooltipForNextFrame(Component.translatable("gui.ic2.reactor.temperature",fraction),g.mouseX(),g.mouseY());
        }
        int output = menu.value(fluid ? HU : EU);
        var text = Component.translatable("gui.ic2.reactor."+(fluid ? "hu" : "eu"),output);
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(leftPos+111,topPos+139);
        if (font.width(text)>94) pose.scale(94f/font.width(text),1);
        g.text(font,text,0,0,0xff57c4da,false);
        pose.popMatrix();
        tip(g,5,160,18,18,Component.translatable("gui.ic2.reactor."+(fluid ? "fluid" : "electric")));
    }
}
