package ic2.port.generation;

import dev.architectury.registry.client.gui.MenuScreenRegistry;
import ic2.port.catalog.CreativeCatalog;
import ic2.port.client.MachineTank;
import ic2.port.steam.SteamMachine;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import ic2.port.client.IndustrialScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import static ic2.port.generation.GeneratorMenu.Reading.*;

/** IC2 XML panels and the drawn thermal-machine screens. Positions use original GUI pixels. */
public final class GeneratorScreen extends IndustrialScreen<GeneratorMenu> {
    private static final int INK=0xff404040, AQUA=0xff000000|5752026, GREEN=0xff000000|2157374, RED=0xff000000|14946604;
    private static final Identifier COMMON=texture("common"), SUN=texture("overlay/solar_sun"), INFO=texture("infobutton");
    private final String name;
    private final List<Component> upgradeHelp;
    private final Identifier art;
    private final DecimalFormat production=new DecimalFormat("#.#");

    public static void register() {
        GeneratorMenu.type.listen(type->MenuScreenRegistry.registerScreenFactory(type,GeneratorScreen::new));
        GeneratorContent.type.listen(ic2.port.rotors.RotorClient::registerMill);
    }

    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("ic2","textures/gui/"+name+".png");
    }
    private GeneratorScreen(GeneratorMenu menu,Inventory inventory,Component title) {
        super(menu,inventory,title,176,menu.height);
        name=menu.layout.name();
        art=texture("gui"+(name.equals("solar_distiller")?"solardestiller":name.replace("_","")));
        upgradeHelp=upgradeHelp(menu.layout);
    }
    private static List<Component> upgradeHelp(GeneratorLayout layout) {
        var slot=layout.cells().stream().filter(c->c.role().equals("upgrade")).findFirst().orElse(null);
        if (slot==null) return List.of();
        var labels=new ArrayList<Component>();
        labels.add(Component.translatable("gui.ic2.compatible_upgrades"));
        for (var entry:CreativeCatalog.STACKS) {
            if (!entry.id().endsWith("_upgrade")) continue;
            var sample=new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse(entry.id())).orElseThrow());
            if (GeneratorInventory.accepts(layout.name(),slot,sample,0,"")) labels.add(sample.getHoverName());
        }
        return List.copyOf(labels);
    }
    @Override protected void init() {
        super.init();
        if (!name.equals("steam_generator")) return;
        for (int i=0;i<GeneratorLayout.CONTROLS.size();i++) {
            var control=GeneratorLayout.CONTROLS.get(i);
            int event=i;
            var label=Component.translatable("ic2.SteamGenerator.gui.info."+(control.pressure()?"pressvalve":"waterinput"))
                    .append(" "+(control.change()>0?"+":"")+control.change());
            addRenderableWidget(new Button(leftPos+control.x(),topPos+control.y(),9,9,label,button->{
                if (minecraft.gameMode!=null && minecraft.player!=null && !minecraft.player.isSpectator())
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId,event);
            },text->text.get()) {
                @Override protected void extractContents(GuiGraphicsExtractor g) {
                    if (isFocused() && !isHovered()) g.outline(getX(),getY(),9,9,0xffffffff);
                }
            });
        }
    }
    private int read(GeneratorMenu.Reading reading) { return menu.value(reading); }
    private void blit(GuiGraphicsExtractor g,Identifier texture,int x,int y,int u,int v,int w,int h) {
        if (w>0 && h>0) g.blit(GuiPipeline.TEXTURED,texture,leftPos+x,topPos+y,u,v,w,h,256,256);
    }
    private static int scaled(int value,int total,int pixels) {
        return total<=0 ? 0 : Math.clamp(Math.round((double)value*pixels/total),0,pixels);
    }
    private void vertical(GuiGraphicsExtractor g,Identifier texture,int x,int y,int u,int v,int w,int h,int fill) {
        blit(g,texture,x,y+h-fill,u,v+h-fill,w,fill);
    }
    private void tip(GuiGraphicsExtractor g,int x,int y,int w,int h,Component text) {
        if (isHovering(x,y,w,h,g.mouseX(),g.mouseY())) g.setTooltipForNextFrame(text,g.mouseX(),g.mouseY());
    }
    private void socket(GuiGraphicsExtractor g,int x,int y) { blit(g,COMMON,x-1,y-1,103,7,18,18); }
    private void background(GuiGraphicsExtractor g) {
        for (int y=-16;y<imageHeight+16;) {
            int h=y==imageHeight-16 ? 32 : Math.min(32,imageHeight-16-y);
            int v=y<0 ? 0 : y==imageHeight-16 ? 64 : 32;
            for (int x=-16;x<imageWidth+16;) {
                int w=x==imageWidth-16 ? 32 : Math.min(32,imageWidth-16-x);
                int u=x<0 ? 0 : x==imageWidth-16 ? 64 : 32;
                blit(g,COMMON,x,y,u,v,w,h);
                x+=w;
            }
            y+=h;
        }
    }
    private void energy(GuiGraphicsExtractor g,int x,int y,boolean bar) {
        int eu=read(ENERGY),total=read(CAPACITY);
        if (bar) {
            blit(g,COMMON,x-4,y-11,128,0,32,32);
            blit(g,COMMON,x,y,132,43,scaled(eu,total,24),9);
        } else {
            blit(g,COMMON,x-4,y-1,96,64,16,16);
            vertical(g,COMMON,x,y,116,65,7,13,scaled(eu,total,13));
        }
        tip(g,x-4,y-2,bar?32:16,16,Component.literal(eu+" / "+total+" EU"));
    }
    private void tank(GuiGraphicsExtractor g,boolean input,int x,int y,int w,int h,int capacity) {
        String id=menu.fluid(input?INPUT_ID:OUTPUT_ID);
        int amount=read(input?INPUT:OUTPUT);
        if (w==0) {
            MachineTank.draw(g,leftPos+x,topPos+y,id,amount,capacity);
            w=20;
            h=55;
        } else if (amount>0) {
            MachineTank.drawColumn(g,leftPos+x,topPos+y+h,w,h,id.equals("c:steam")?"ic2:steam":id,amount,capacity);
        }
        var label=Component.empty();
        if (amount>0 && !id.isEmpty()) label.append(MachineTank.name(id)).append("\n");
        tip(g,x,y,w,h,label.append(amount+" / "+capacity+" mB"));
    }
    private void xml(GuiGraphicsExtractor g) {
        if (name.equals("solid_heat_generator")) blit(g,art,48,45,47,44,81,36);
        if (name.equals("steam_repressurizer")) blit(g,art,0,0,0,0,176,166);
        for (int i=0;i<36;i++) socket(g,8+i%9*18,menu.layout.playerY()+i/9*18+(i>=27?4:0));
        for (var cell:menu.layout.cells()) socket(g,cell.x(),cell.y());
        for (var widget:menu.layout.widgets()) {
            int x=widget.x(),y=widget.y();
            switch (widget.type()) {
                case "energygauge" -> energy(g,x,y,widget.style().equals("bar"));
                case "fluidtank" -> tank(g,!widget.name().equals("output"),x,y,widget.width(),widget.height(),
                        name.equals("geo_generator") ? 8000 : 10000);
                case "gauge" -> {
                    switch (widget.style()) {
                        case "bucket" -> {
                            blit(g,COMMON,x,y,96,111,14,16);
                            vertical(g,COMMON,x,y,110,111,14,16,scaled(read(FUEL),read(FULL_FUEL),16));
                        }
                        case "progresswind" -> {
                            blit(g,COMMON,x,y,242,read(ACTIVE)>0?77:63,13,13);
                            vertical(g,COMMON,x,y,242,91,13,13,scaled(read(PROGRESS),1000,13));
                        }
                        case "fuel" -> {
                            blit(g,COMMON,x,y,96,80,16,16);
                            vertical(g,COMMON,x,y,112,80,13,13,scaled(read(FUEL),read(FULL_FUEL),13));
                        }
                    }
                }
            }
        }
        if (name.equals("solar_generator")) {
            g.blit(GuiPipeline.TEXTURED,SUN,leftPos+81,topPos+45,0,0,14,14,28,14);
            if (read(ACTIVE)>0) g.blit(GuiPipeline.TEXTURED,SUN,leftPos+81,topPos+45,14,0,14,14,28,14);
        }
    }
    private void boiler(GuiGraphicsExtractor g) {
        tank(g,true,10,155,75,47,10000);
        int temperature=read(TEMPERATURE),scale=read(SCALE);
        vertical(g,art,13,70,177,1,7,76,scaled(temperature,5000,76));
        vertical(g,art,155,61,187,1,7,58,scaled(scale,SteamMachine.maxScale(),58));
        tip(g,12,69,9,78,tr("SteamGenerator.gui.systemheat",temperature/10f));
        tip(g,154,60,9,60,tr("SteamGenerator.gui.calcification",
                Math.round(10000f*scale/SteamMachine.maxScale())/100f).append("%"));
        tip(g,91,172,59,13,tr("SteamGenerator.gui.info.waterinput"));
        tip(g,31,133,111,13,tr("SteamGenerator.gui.info.heatinput"));
        tip(g,22,35,42,13,tr("SteamGenerator.gui.info.pressvalve"));
        tip(g,66,25,81,13,tr("SteamGenerator.gui.info.fluidoutput"));
    }

    private void thermal(GuiGraphicsExtractor g) {
        blit(g,art,0,0,0,0,imageWidth,menu.layout.height());
        switch (name) {
            case "steam_generator" -> boiler(g);
            case "rt_heat_generator" -> tip(g,49,66,79,13,tr("RTHeatGenerator.gui.tooltipheat"));
            case "electric_kinetic_generator" -> {
                for (int i=0;i<10;i++) socket(g,44+18*(i%5),27+18*(i/5));
                energy(g,12,44,false);
                tip(g,43,26,90,36,tr("ElectricKineticGenerator.gui.motors"));
                tip(g,29,66,119,13,tr("ElectricKineticGenerator.gui.tooltipkin"));
            }
            case "fluid_heat_generator" -> tank(g,true,70,20,0,0,10000);
            case "stirling_kinetic_generator" -> {
                tank(g,true,19,47,12,44,2000);
                tank(g,false,145,47,12,44,2000);
            }
            case "solar_distiller" -> {
                tank(g,true,37,43,53,18,10000);
                tank(g,false,115,55,17,43,10000);
                if (read(ACTIVE)>0) blit(g,art,36,26,0,184,97,29);
            }
            case "fermenter" -> {
                tank(g,true,38,49,48,30,10000);
                tank(g,false,125,22,0,0,2000);
                blit(g,art,42,41,177,10,scaled(read(HEAT),read(MAXIMUM),40),3);
                blit(g,art,38,88,177,1,scaled(read(PROGRESS),SteamMachine.fertilizerInterval(),40),7);
                tip(g,41,40,42,5,tr("Fermenter.gui.info.conversion").append(" "+100L*read(HEAT)/Math.max(1,read(MAXIMUM))+"%"));
                tip(g,37,87,42,9,tr("Fermenter.gui.info.waste"));
            }
            case "condenser" -> {
                for (int x:new int[]{26,134}) {
                    socket(g,x,26);
                    socket(g,x,44);
                    tip(g,x-1,25,18,36,tr("Condenser.gui.tooltipvent",2));
                }
                energy(g,12,26,false);
                tank(g,true,46,27,84,33,100000);
                tank(g,false,46,74,84,15,1000);
                blit(g,art,47,63,1,185,scaled(read(PROGRESS),10000,82),7);
            }
            case "steam_kinetic_generator" -> {
                tank(g,false,75,21,26,26,1000);
                if (read(TURBINE)==0) tip(g,80,26,16,16,tr("SteamKineticGenerator.gui.turbineslot"));
                if (read(TURBINE)>0 && read(VENTING)>0) {
                    blit(g,art,36,20,176,0,30,26);
                    tip(g,36,20,30,26,tr("SteamKineticGenerator.gui.ventingWarning"));
                }
                if (read(TURBINE)>0 && read(THROTTLED)>0) {
                    blit(g,art,110,20,176,0,30,26);
                    tip(g,110,20,30,26,tr("SteamKineticGenerator.gui.condensationwarrning"));
                }
            }
        }
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        if (menu.layout.dynamic() || !menu.extra.isEmpty()) background(g);
        if (menu.layout.dynamic()) xml(g);
        else thermal(g);
        if (name.equals("solid_heat_generator")) tip(g,48,66,79,13,tr("SolidHeatGenerator.gui.tooltipheat"));
        for (var cell:menu.extra) socket(g,cell.x(),cell.y());
        if (!upgradeHelp.isEmpty()) {
            blit(g,INFO,3,3,0,0,10,10);
            int x=g.mouseX()-leftPos, y=g.mouseY()-topPos;
            if (x>=0 && x<=12 && y>=0 && y<=12)
                g.setComponentTooltipForNextFrame(font,upgradeHelp,g.mouseX(),g.mouseY());
        }
    }
    private static net.minecraft.network.chat.MutableComponent tr(String id,Object... args) {
        return Component.translatable("ic2."+id,args);
    }
    private void line(GuiGraphicsExtractor g,Component value,int x,int y,int width,int color,boolean center) {
        int size=font.width(value);
        if (size<=width) {
            g.text(font,value,x+(center ? (width-size)/2 : 0),y,color,false);
            return;
        }
        // Legacy Unicode was narrower. Fit translated titles and long live measurements
        // to their own display without painting over adjacent gauges or buttons.
        g.pose().pushMatrix();
        g.pose().translate(x,y);
        g.pose().scale((float)width/size,1);
        g.text(font,value,0,0,color,false);
        g.pose().popMatrix();
    }
    private void center(GuiGraphicsExtractor g,Component value,int x,int y,int width,int color) {
        line(g,value,x,y,width,color,true);
    }
    private Component perTick(int amount) {
        return Component.literal(String.valueOf(amount)).append(tr("generic.text.mb")).append(tr("generic.text.tick"));
    }
    private void boilerLabels(GuiGraphicsExtractor g) {
        center(g,perTick(read(FLOW)),91,175,59,GREEN);
        line(g,tr("SteamGenerator.gui.heatInput",read(HEAT)),35,136,103,GREEN,false);
        line(g,tr("SteamGenerator.gui.pressurevalve",read(PRESSURE)),26,38,35,GREEN,false);
        line(g,perTick(read(RATE)),70,28,73,GREEN,false);
        String output=switch (menu.fluid(OUTPUT_ID)) {
            case "ic2:steam" -> "steam";
            case "ic2:superheated_steam" -> "hotsteam";
            case "minecraft:water" -> "water";
            case "ic2:distilled_water" -> "destiwater";
            default -> "";
        };
        if (!output.isEmpty()) line(g,tr("SteamGenerator.output."+output),70,48,92,GREEN,false);
    }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {
        // Solar distiller has an upgrade socket at (152,8), level with the title.
        int margin=name.equals("solar_distiller")?26:upgradeHelp.isEmpty()?7:15;
        center(g,title,margin,6,imageWidth-2*margin,INK);
        if (menu.layout.title()) g.text(font,playerInventoryTitle,8,menu.layout.playerY()-11,INK,false);
        switch (name) {
            case "steam_generator" -> boilerLabels(g);
            case "steam_repressurizer" -> {
                if (read(EXTERNAL_STEAM)==0) {
                    center(g,tr("SteamRepressurizer.te.top"),54,19,68,INK);
                    center(g,tr("SteamRepressurizer.te.bottom"),54,63,68,INK);
                }
            }
            case "solid_heat_generator","rt_heat_generator" ->
                    center(g,Component.literal(read(HEAT)+" / "+read(MAXIMUM)),name.startsWith("solid")?48:49,69,79,AQUA);
            case "electric_kinetic_generator" ->
                    center(g,tr("ElectricKineticGenerator.gui.kUmax",read(MAXIMUM),1000),29,69,119,AQUA);
            case "fluid_heat_generator" -> {
                line(g,tr("FluidHeatGenerator.gui.info.Emit").append(""+read(HEAT)),96,33,72,AQUA,false);
                line(g,tr("FluidHeatGenerator.gui.info.MaxEmit").append(""+read(MAXIMUM)),96,52,72,AQUA,false);
            }
            case "kinetic_generator","stirling_generator" -> {
                line(g,tr("KineticGenerator.gui.Bandwidth",production.format(read(MAXIMUM)/10.0)),41,33,127,INK,false);
                line(g,tr("KineticGenerator.gui.Output",production.format(read(RATE)/10.0)),41,45,127,INK,false);
            }
            case "steam_kinetic_generator" -> {
                String state=read(TURBINE)==0 ? "error.noturbine" : read(BLOCKED_BY_WATER)>0 ? "error.filledupwithwater"
                        : read(ACTIVE)>0 ? "aktive" : "waiting";
                boolean ready=!state.startsWith("error");
                line(g,tr("SteamKineticGenerator.gui."+state),12,54,152,ready?GREEN:RED,false);
                if (ready) line(g,tr("SteamKineticGenerator.gui.turbine.ouput",read(RATE)),12,71,152,GREEN,false);
            }
        }
    }
}
