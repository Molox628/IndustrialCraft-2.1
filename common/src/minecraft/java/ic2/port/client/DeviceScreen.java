package ic2.port.client;

import ic2.port.devices.DeviceMenu;
import ic2.port.devices.Electrolysis;
import ic2.port.devices.LiquidExchange;
import ic2.port.devices.LoaderGrid;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.components.Button;
import ic2.port.devices.MagneticPole;
import ic2.port.logic.MachineCanner;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import static ic2.port.devices.DeviceLayout.*;
import static ic2.port.devices.DeviceLayout.Field.*;

/** The common dynamic GUI and the original dedicated panels of the industrial devices. */
public final class DeviceScreen extends IndustrialScreen<DeviceMenu> {
    private static final int INK=0xff404040;
    private static final Identifier COMMON=texture("common"), INFO=texture("infobutton");
    private final Identifier background;
    private final LoaderMap map;

    private static Identifier texture(String file) {
        return Identifier.fromNamespaceAndPath("ic2","textures/gui/"+file+".png");
    }
    private static Component label(String key,Object... args) {
        return Component.translatable("gui.ic2.device."+key,args);
    }

    public DeviceScreen(DeviceMenu menu,Inventory player,Component title) {
        super(menu,player,title,176,menu.layout.height());
        map=menu.layout.name().equals(LOADER) ? new LoaderMap(menu) : null;
        background=switch (menu.layout.name()) {
            case TRADE,TRADE_ADMIN -> texture("guitradeomatopen");
            case TRADE_BUY -> texture("guitradeomatclosed");
            case ENERGY -> texture("guienergyomatopen");
            case ENERGY_BUY -> texture("guienergyomatclosed");
            case LOADER -> texture("guichunkloader");
            case MAGNETIZER -> texture("guimagnetizer");
            case ELECTROLYZER -> texture("guielectrolyzer");
            case EXCHANGER -> texture("guiheatsourcefluid");
            case NUKE -> texture("guinuke");
            default -> COMMON;
        };
    }

    @Override protected void init() {
        super.init();
        if (menu.layout.name().equals(TRADE_ADMIN)) control(152,4,20,20,"∞",0);
        if (menu.layout.name().equals(ENERGY)) {
            String[] amounts={"100k","10k","1k","100"};
            for (int i=0; i<8; i++)
                control(102+32*(i/4),16+10*(i%4),32,10,(i<4 ? "-" : "+")+amounts[i%4],i);
        }
    }

    private void control(int x,int y,int w,int h,String caption,int event) {
        addRenderableWidget(Button.builder(Component.literal(caption),button -> {
            if (minecraft.gameMode!=null && minecraft.player!=null && !minecraft.player.isSpectator())
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId,event);
        }).bounds(leftPos+x,topPos+y,w,h).build());
    }

    @Override public boolean mouseClicked(MouseButtonEvent event,boolean doubleClick) {
        if (map!=null && event.isLeftMouse()) {
            int button=LoaderGrid.hit((int)event.x()-leftPos,(int)event.y()-topPos);
            if (button>=0) {
                if (minecraft.gameMode!=null && minecraft.player!=null && !minecraft.player.isSpectator())
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId,button);
                return true;
            }
        }
        return super.mouseClicked(event,doubleClick);
    }

    private void text(GuiGraphicsExtractor g,Component text,int x,int y,int width,int ink,boolean centered) {
        int length=font.width(text);
        float scale=length<=width ? 1f : (float)width/length;
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(centered ? x-Math.round(length*scale/2) : x,y);
        pose.scale(scale,1f);
        g.text(font,text,0,0,ink,false);
        pose.popMatrix();
    }

    private void commerce(GuiGraphicsExtractor g) {
        g.text(font,playerInventoryTitle,8,72,INK,false);
        String stock=menu.value(STOCK)<0 ? "∞" : Integer.toString(menu.value(STOCK));
        Component offer=Component.literal(menu.value(OFFER)+" EU");
        switch (menu.layout.name()) {
            case TRADE,TRADE_ADMIN -> {
                text(g,label("want"),12,23,36,INK,false);
                text(g,label("offer"),12,57,36,INK,false);
                text(g,label("trades0"),108,28,60,INK,false);
                text(g,label("trades1"),108,36,60,INK,false);
                text(g,Component.literal(Integer.toString(menu.value(SALES))),112,44,56,INK,false);
                text(g,label("stock").copy().append(" "+stock),108,60,60,INK,false);
            }
            case TRADE_BUY -> {
                text(g,label("want"),12,23,36,INK,false);
                text(g,label("offer"),12,42,36,INK,false);
                text(g,label("stock"),12,60,36,INK,false);
                text(g,Component.literal(stock),50,60,80,menu.value(STOCK)==0 ? 0xffff5555 : INK,false);
            }
            case ENERGY -> {
                text(g,label("offer"),100,60,66,INK,false);
                text(g,offer,100,68,66,INK,false);
            }
            case ENERGY_BUY -> {
                text(g,label("want"),12,21,36,INK,false);
                text(g,label("offer"),12,39,36,INK,false);
                text(g,offer,50,39,86,INK,false);
                text(g,label("paid",menu.value(PAID)),12,57,124,INK,false);
            }
        }
    }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {
        if (!menu.layout.name().equals(NUKE)) text(g,title,88,6,menu.layout.upgrades().isEmpty() ? 160 : 124,INK,true);
        if (menu.layout.shop()) commerce(g);
        if (menu.layout.guide()!=null && menu.layout.guide().inventoryTitle())
            g.text(font,playerInventoryTitle,8,menu.layout.guide().inventoryY()-11,INK,false);
        if (map!=null) {
            text(g,Component.literal(map.selected()+" /"),8,16,15,INK,false);
            g.text(font,""+LoaderGrid.LIMIT,8,25,INK,false);
        }
        if (menu.layout.name().equals(MAGNETIZER)) {
            var boots=menu.slots.get(menu.layout.machineStart()+5).getItem();
            boolean metal=MagneticPole.metal(BuiltInRegistries.ITEM.getKey(boots.getItem()).toString());
            text(g,label(metal ? "metal" : "no_metal"),18,66,132,0xff000000|(metal ? 4259648 : 16728128),false);
        }
        if (menu.layout.name().equals(EXCHANGER))
            text(g,label("heat_rate",menu.value(HEAT),menu.value(MAX_HEAT)),89,30,138,0xff000000|5752026,true);
    }

    private void region(GuiGraphicsExtractor g,Identifier image,int x,int y,int u,int v,int width,int height) {
        if (width>0 && height>0) g.blit(GuiPipeline.TEXTURED,image,leftPos+x,topPos+y,u,v,width,height,256,256);
    }
    private boolean over(GuiGraphicsExtractor g,int x,int y,int w,int h) {
        return isHovering(x,y,w,h,g.mouseX(),g.mouseY());
    }
    private void tip(GuiGraphicsExtractor g,int x,int y,int w,int h,Component value) {
        if (over(g,x,y,w,h)) g.setTooltipForNextFrame(value,g.mouseX(),g.mouseY());
    }

    private int scaled(Field value,Field max,int length) {
        return Math.clamp(Math.round((double)length*menu.value(value)/Math.max(1,menu.value(max))),0,length);
    }
    private void bolt(GuiGraphicsExtractor g,int x,int y) {
        int h=scaled(EU,CAPACITY,13);
        region(g,COMMON,x-4,y-1,96,64,16,16);
        region(g,COMMON,x,y+13-h,116,78-h,7,h);
        tip(g,x-4,y-1,16,16,Component.literal(menu.value(EU)+" / "+menu.value(CAPACITY)+" EU"));
    }
    private void fluid(GuiGraphicsExtractor g,int x,int y,String fluid,int amount,int capacity,String side) {
        region(g,COMMON,x,y,8,160,18,18);
        if (!fluid.isEmpty() && amount>0) MachineTank.drawFluid(g,leftPos+x+1,topPos+y+1,16,16,fluid);
        if (!over(g,x,y,18,18) || amount==0 && capacity==0) return;
        var lines=new ArrayList<Component>();
        lines.add(amount>0 ? MachineTank.name(fluid) : label("empty"));
        lines.add(capacity>0 ? label("capacity",amount,capacity) : label("amount",amount));
        if (!side.isEmpty()) lines.add(label("electrolyzer_output",label(side)));
        g.setComponentTooltipForNextFrame(font,lines,g.mouseX(),g.mouseY());
    }
    private void tank(GuiGraphicsExtractor g,int x,Field volume,Field fluidId) {
        int amount=menu.value(volume);
        String fluid=MachineCanner.fluidName(menu.value(fluidId));
        if (amount>0) {
            MachineTank.drawColumn(g,leftPos+x,topPos+91,12,44,fluid,amount,LiquidExchange.CAPACITY);
        }
        if (over(g,x,47,12,44)) g.setComponentTooltipForNextFrame(font,List.of(
                amount==0 ? label("empty") : MachineTank.name(fluid),
                label("capacity",amount,LiquidExchange.CAPACITY)),g.mouseX(),g.mouseY());
    }
    private void exchanger(GuiGraphicsExtractor g) {
        tank(g,19,INPUT,INPUT_FLUID);
        tank(g,145,OUTPUT,OUTPUT_FLUID);
        tip(g,20,28,138,13,label("heat"));
        for (int i=0; i<menu.layout.cells().size(); i++) {
            var cell=menu.layout.cells().get(i);
            if (cell.role()==Role.CONDUCTOR && !menu.slots.get(i+menu.layout.machineStart()).hasItem())
                tip(g,cell.x(),cell.y(),16,16,label("conductor"));
        }
    }

    private void electrolyzer(GuiGraphicsExtractor g) {
        bolt(g,12,44);
        for (var cell : menu.layout.cells()) if (cell.role()==Role.LEGACY) {
            region(g,COMMON,cell.x()-1,cell.y()-1,103,7,18,18);
            tip(g,cell.x(),cell.y(),16,16,label("legacy"));
        }
        fluid(g,78,16,Electrolysis.INPUT,menu.value(INPUT),8000,"");
        boolean recipe=menu.value(INPUT_FLUID)>0;
        for (int i=0; i<5; i++) {
            int x=36+21*i;
            if (recipe && i==1) fluid(g,x,61,Electrolysis.DOWN,Electrolysis.HYDROGEN,0,"down");
            else if (recipe && i==3) fluid(g,x,61,Electrolysis.UP,Electrolysis.OXYGEN,0,"up");
            else fluid(g,x,61,"",0,0,"");
        }
        if (recipe) region(g,COMMON,60,36,1,232,54,scaled(PROGRESS,DURATION,23));
        tip(g,39,36,96,23,label("electrolyzer_recipe"));
    }

    private void dynamic(GuiGraphicsExtractor g) {
        var guide=menu.layout.guide();
        if (background==COMMON) {
            for (int y=-16; y<imageHeight+16;) {
                int h=y==imageHeight-16 ? 32 : Math.min(32,imageHeight-16-y);
                for (int x=-16; x<imageWidth+16;) {
                    int w=x==imageWidth-16 ? 32 : Math.min(32,imageWidth-16-x);
                    region(g,COMMON,x,y,x<0 ? 0 : x==imageWidth-16 ? 64 : 32,
                            y<0 ? 0 : y==imageHeight-16 ? 64 : 32,w,h);
                    x+=w;
                }
                y+=h;
            }
        }
        for (int i=0; i<36; i++) region(g,COMMON,guide.inventoryX()-1+i%9*18,
                guide.inventoryY()-1+i/9*18+(i>=27 ? 4 : 0),103,7,18,18);
        for (int i=0; i<menu.layout.cells().size(); i++) {
            var cell=menu.layout.cells().get(i);
            region(g,COMMON,cell.x()-1,cell.y()-1,103,7,18,18);
            if (menu.layout.name().equals(REACTOR_PORT) && menu.slots.get(i).getItem().isEmpty())
                tip(g,cell.x()-1,cell.y()-1,18,18,label("reactor_fluid_port"));
            if (cell.role()==Role.ALIAS) {
                var original=menu.slots.get(menu.layout.canonical(i)).getItem();
                if (!original.isEmpty()) {
                    g.item(original,leftPos+cell.x(),topPos+cell.y());
                    g.itemDecorations(font,original,leftPos+cell.x(),topPos+cell.y());
                    tip(g,cell.x(),cell.y(),16,16,original.getHoverName());
                }
            }
        }
        for (var widget : guide.widgets()) {
            int x=widget.x(), y=widget.y();
            if (widget.type().equals("gauge") && widget.style().equals("fuel")) {
                int h=scaled(PROGRESS,DURATION,13);
                region(g,COMMON,x,y,96,80,16,16);
                region(g,COMMON,x,y+13-h,112,93-h,13,h);
                tip(g,x,y,16,16,Component.literal(menu.value(PROGRESS)+" / "+menu.value(DURATION)+" t"));
            }
            if (widget.type().equals("fluidslot"))
                fluid(g,x,y,MachineCanner.fluidName(menu.value(INPUT_FLUID)),menu.value(INPUT),64000,"");
        }
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        if (background!=COMMON) region(g,background,0,0,0,0,imageWidth,imageHeight);
        switch (menu.layout.name()) {
            case LOADER -> {
                bolt(g,12,125);
                map.draw(g,minecraft.level,leftPos,topPos);
            }
            case ELECTROLYZER -> electrolyzer(g);
            case MAGNETIZER -> bolt(g,11,28);
            case EXCHANGER -> exchanger(g);
            case TRADE,TRADE_ADMIN,TRADE_BUY -> {}
            case ENERGY,ENERGY_BUY -> {
                int x=menu.layout.name().equals(ENERGY) ? 60 : 143;
                tip(g,x,34,16,18,label("energy_buffer").copy().append(" "+menu.value(EU)+" / "+menu.value(CAPACITY)+" EU"));
            }
            default -> dynamic(g);
        }
        if (!menu.layout.upgrades().isEmpty()) {
            region(g,INFO,3,3,0,0,10,10);
            if (over(g,0,0,13,13)) {
                var lines=new ArrayList<Component>();
                lines.add(Component.translatable("gui.ic2.compatible_upgrades"));
                for (String upgrade : menu.layout.upgrades()) lines.add(Component.translatable("item.ic2."+upgrade));
                g.setComponentTooltipForNextFrame(font,lines,g.mouseX(),g.mouseY());
            }
        }
    }
}
