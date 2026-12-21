package ic2.port.automation;

import dev.architectury.registry.client.gui.MenuScreenRegistry;
import ic2.port.transport.TankItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import ic2.port.client.IndustrialScreen;
import net.minecraft.client.input.MouseButtonInfo;
import ic2.port.transport.TankSprites;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import static ic2.port.automation.Automation.*;

/** Original machine art, gauges, weighted matrix and hit boxes. All decisions are made by AutomationMenu. */
public final class AutomationScreen extends IndustrialScreen<AutomationMenu> {
    private static final Identifier COMMON = image("common");
    private static final Identifier INFO = image("infobutton");
    private static final int INK = 0xff404040;
    private static final String[] SIDE = {"bottom","top","north","south","west","east"};
    private final Automation kind;
    private final Identifier panel;
    private final List<Control> controls = new ArrayList<>();
    private final List<Component> upgrades = new ArrayList<>();
    private List<Component> captions = List.of();
    private Button page;

    public static void register() {
        AutomationMenu.type.listen(type -> MenuScreenRegistry.registerScreenFactory(type,AutomationScreen::new));
    }

    private static Identifier image(String name) {
        return Identifier.fromNamespaceAndPath("ic2","textures/gui/"+name+".png");
    }

    private static Component label(String name,Object... args) {
        return Component.translatable("gui.ic2.automation."+name,args);
    }

    private AutomationScreen(AutomationMenu menu, Inventory inv, Component title) {
        super(menu,inv,title,menu.layout.width(),menu.layout.height());
        kind = menu.layout.kind();
        panel = image("gui"+kind.name().toLowerCase(Locale.ROOT).replace("_",""));
        if (!menu.layout.recovery() && (kind == BATCH_CRAFTER || kind == SORTING_MACHINE)) {
            upgrades.add(Component.translatable("gui.ic2.transport.upgrades"));
            for (String id : AutomationEntity.UPGRADES) if (kind != SORTING_MACHINE || id.equals("ic2:transformer_upgrade"))
                upgrades.add(Component.translatable("item."+id.replace(':','.')));
        }
    }

    private void send(int action) {
        if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId,action);
    }

    private final class Control extends Button {
        final int action;
        final Component initial;
        int lastDefault = -1;

        Control(int id,int x,int y,int w,int h,Component message) {
            super(leftPos+x,topPos+y,w,h,message,ignored -> send(id),DEFAULT_NARRATION);
            action = id;
            initial = kind.weighted() ? Component.literal("UNSWED".substring(id%6,id%6+1)) : Component.empty();
            if (kind.weighted()) setOverrideRenderHighlightedSprite(() -> selected() || isHovered() || isFocused());
            setTooltip(Tooltip.create(message));
        }

        private boolean selected() { return menu.priority(action/6) == AutomationLayout.side(action%6); }
        @Override protected boolean isValidClickButton(MouseButtonInfo mouse) {
            return mouse.isLeftMouse() || mouse.isRightMouse();
        }

        @Override protected void extractContents(GuiGraphicsExtractor g) {
            if (kind.weighted()) {
                extractDefaultSprite(g);
                int color = !active ? 0xffa0a0a0 : selected() || isHovered() || isFocused() ? 0xffffffa0 : 0xffe0e0e0;
                g.text(AutomationScreen.this.font,initial,getX()+8-AutomationScreen.this.font.width(initial)/2,
                        getY()+4,color,true);
                // The inlet column has no click target, but still names its side on hover.
                if (!active && getRectangle().containsPoint(g.mouseX(),g.mouseY()))
                    g.setTooltipForNextFrame(getMessage(),g.mouseX(),g.mouseY());
            } else {
                if (kind == SORTING_MACHINE)
                    g.blit(GuiPipeline.TEXTURED,panel,getX(),getY(),230,menu.fallback()==action?33:15,18,18,256,256);
                if (isHovered() || isFocused()) g.fill(getX(),getY(),getX()+getWidth(),getY()+getHeight(),0x80ffffff);
            }
        }
    }

    private void control(int id,int x,int y,int w,int h,Component message) {
        controls.add(addRenderableWidget(new Control(id,x,y,w,h,message)));
    }

    @Override protected void init() {
        super.init();
        controls.clear();
        boolean back = menu.layout.recovery();
        if (!back) switch (kind) {
            case WEIGHTED_ITEM_DISTRIBUTOR, WEIGHTED_FLUID_DISTRIBUTOR -> {
                captions = List.of(label("highest"),Component.literal("↑"),label("priority"),
                        Component.literal("↓"),label("lowest"));
                for (int row = 0; row < 5; row++) for (int col = 0; col < 6; col++)
                    control(row*6+col,63+18*col,17+18*row,16,16,label(SIDE[AutomationLayout.side(col)]));
            }
            case SORTING_MACHINE -> {
                for (int side = 0; side < 6; side++) control(side,42,18+side*20,18,18,label(SIDE[side]));
            }
            case FLUID_DISTRIBUTOR -> control(0,117,58,19,9,label("mode"));
            case FLUID_REGULATOR -> {
                for (int i = 0; i < 8; i++) {
                    int delta = AutomationLayout.rateDelta(i);
                    control(i,102+10*(i%4),i<4?44:68,9,9,label("unit",(delta>0?"+":"")+delta));
                }
                control(8,151,44,11,9,label("tick"));
                control(9,151,68,11,9,label("second"));
            }
            default -> {}
        }
        int x = back ? 5 : switch (kind) {
            case BATCH_CRAFTER -> 126;
            case SORTING_MACHINE -> 24;
            case FLUID_REGULATOR -> 35;
            default -> 6;
        };
        int y = back ? 3 : switch (kind) {
            case BATCH_CRAFTER -> 63;
            case SORTING_MACHINE -> 20;
            case FLUID_REGULATOR -> 58;
            default -> 3;
        };
        page = addRenderableWidget(Button.builder(Component.literal(back?"<":">"),ignored -> send(AutomationLayout.PAGE))
                .bounds(leftPos+x,topPos+y,14,13).build());
        page.setTooltip(Tooltip.create(Component.translatable(back?"gui.back":"gui.ic2.transport.recovery")));
        refresh();
    }

    private void refresh() {
        boolean canEdit = minecraft.player != null && !minecraft.player.isSpectator();
        page.setVisible(menu.showRecovery());
        page.active = canEdit && menu.getCarried().isEmpty();
        for (var button : controls) {
            button.active = canEdit && !menu.disabled()
                    && (!kind.weighted() || menu.facing() != AutomationLayout.side(button.action%6));
            if (kind == SORTING_MACHINE && button.lastDefault != menu.fallback()) {
                button.lastDefault = menu.fallback();
                button.setTooltip(Tooltip.create(label(menu.fallback()==button.action?"default":"whitelist")));
            }
        }
    }
    @Override protected void containerTick() { super.containerTick(); refresh(); }

    private void fit(GuiGraphicsExtractor g,Component message,int x,int y,int width,int color) {
        int size = font.width(message);
        if (size <= width) {
            g.text(font,message,x,y,color,false);
            return;
        }
        g.pose().pushMatrix();
        g.pose().translate(x,y);
        g.pose().scale((float)width/size,1);
        g.text(font,message,0,0,color,false);
        g.pose().popMatrix();
    }
    private int titleWidth() {
        return imageWidth - (menu.layout.recovery() || menu.showRecovery() ? 42 : kind == BATCH_CRAFTER ? 52 : 30);
    }
    @Override protected void extractLabels(GuiGraphicsExtractor g) {
        int width = Math.min(titleWidth(),font.width(title));
        fit(g,title,(imageWidth-width)/2,6,width,INK);
        if (menu.layout.recovery()) {
            g.text(font,playerInventoryTitle,8,imageHeight-93,INK,false);
            return;
        }
        if (kind.weighted()) {
            for (int i = 0; i < 5; i++) fit(g,captions.get(i),8,21+18*i,53,INK);
        } else if (kind == FLUID_DISTRIBUTOR) {
            g.text(font,label("mode"),112,47,0xff57c4da,false);
            fit(g,label(menu.mode()?"concentrate":"distribute"),95,71,64,0xff57c4da);
        } else if (kind == FLUID_REGULATOR) {
            g.text(font,label("unit",menu.rate()),105,57,0xff20eb3e,false);
            g.text(font,label(menu.mode()?"tick":"second"),145,57,0xff20eb3e,false);
        }
    }

    private void area(GuiGraphicsExtractor g,int x,int y,int u,int v,int w,int h) {
        g.blit(GuiPipeline.TEXTURED,COMMON,leftPos+x,topPos+y,u,v,w,h,256,256);
    }
    private boolean hover(GuiGraphicsExtractor g,int x,int y,int w,int h) {
        return isHovering(x,y,w,h,g.mouseX(),g.mouseY());
    }

    private void bolt(GuiGraphicsExtractor g,int x,int y) {
        int filled = Math.clamp(Math.round(13.0*menu.energy()/Math.max(1,menu.capacity())),0,13);
        area(g,x-4,y-1,96,64,16,16);
        if (filled > 0) area(g,x,y+13-filled,116,78-filled,7,filled);
        if (hover(g,x-4,y-1,16,16)) g.setTooltipForNextFrame(
                Component.literal(menu.energy()+" / "+menu.capacity()+" EU"),g.mouseX(),g.mouseY());
    }

    private void liquid(GuiGraphicsExtractor g,int x,int y,int w,int h,boolean frame) {
        String fluid = menu.fluid();
        int amount = menu.amount();
        if (frame) area(g,x-4,y-4,amount>0?6:70,100,20,55);
        if (amount > 0) {
            TankSprites.drawColumn(g,fluid,amount,leftPos+x,topPos+y+h,w,h*Math.clamp((float)amount/kind.tank,0f,1f));
        }
        if (frame && amount > 0) area(g,x-4,y-4,38,100,20,55);
        if (hover(g,x,y,w,h)) {
            Component tip = TankItem.describe(fluid,amount,kind.tank).getFirst();
            if (amount > 0) tip = tip.copy().append(": ").append(label("unit",amount));
            g.setTooltipForNextFrame(tip,g.mouseX(),g.mouseY());
        }
    }

    private void recovery(GuiGraphicsExtractor g) {
        for (int y = -16; y < imageHeight+16;) {
            int h = y == imageHeight-16 ? 32 : Math.min(32,imageHeight-16-y);
            int v = y < 0 ? 0 : y == imageHeight-16 ? 64 : 32;
            for (int x = -16; x < imageWidth+16;) {
                int w = x == imageWidth-16 ? 32 : Math.min(32,imageWidth-16-x);
                int u = x < 0 ? 0 : x == imageWidth-16 ? 64 : 32;
                area(g,x,y,u,v,w,h);
                x += w;
            }
            y += h;
        }
        for (var slot : menu.slots) area(g,slot.x-1,slot.y-1,103,7,18,18);
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        if (menu.layout.recovery()) { recovery(g); return; }
        g.blit(GuiPipeline.TEXTURED,panel,leftPos,topPos,0,0,imageWidth,imageHeight,256,256);
        if (font.width(title)>titleWidth() && hover(g,20,3,imageWidth-40,12))
            g.setTooltipForNextFrame(title,g.mouseX(),g.mouseY());
        if (!upgrades.isEmpty()) {
            g.blit(GuiPipeline.TEXTURED,INFO,leftPos+3,topPos+3,0,0,10,10,256,256);
            if (hover(g,0,0,13,13)) g.setComponentTooltipForNextFrame(font,upgrades,g.mouseX(),g.mouseY());
        }
        switch (kind) {
            case BATCH_CRAFTER -> {
                bolt(g,12,45);
                area(g,85,35,160,0,32,16);
                int width = Math.clamp(Math.round(22.0*menu.progress()/menu.duration()),0,22);
                if (width > 0) area(g,90,35,165,16,width,15);
                var preview = menu.preview();
                if (!preview.isEmpty()) {
                    g.item(preview,leftPos+94,topPos+14);
                    g.itemDecorations(font,preview,leftPos+94,topPos+14);
                    if (hover(g,94,14,16,16)) g.setTooltipForNextFrame(font,preview,g.mouseX(),g.mouseY());
                }
            }
            case SORTING_MACHINE -> {
                bolt(g,174,220);
                for (int side = 0; side < 6; side++)
                    g.blit(GuiPipeline.TEXTURED,panel,leftPos+60,topPos+18+20*side,212,menu.connected(side)?15:33,
                            18,18,256,256);
            }
            case FLUID_DISTRIBUTOR -> {
                liquid(g,29,38,55,47,false);
                if (hover(g,93,70,67,12))
                    g.setTooltipForNextFrame(label(menu.mode()?"concentrate":"distribute"),g.mouseX(),g.mouseY());
            }
            case FLUID_REGULATOR -> { bolt(g,12,39); liquid(g,82,38,12,47,true); }
            case WEIGHTED_FLUID_DISTRIBUTOR -> liquid(g,33,111,110,10,false);
            default -> {}
        }
    }
}
