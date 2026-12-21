package ic2.port.client;

import ic2.port.matter.MatterLayout;
import ic2.port.matter.MatterMenu;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import static ic2.port.matter.MatterLayout.*;
import static ic2.port.matter.MatterLayout.Field.*;

/** GuiMatter, GuiScanner, GuiPatternStorage, GuiReplicator and the two solid UU machines. */
public final class MatterScreen extends IndustrialScreen<MatterMenu> {
    private static final int INK = 0xff404040, GREEN = 0xff20eb3e, YELLOW = 0xffebec20, RED = 0xffd71010;
    private static final Identifier COMMON = texture("common"), INFO = texture("infobutton");
    private final Identifier background;
    private final List<Control> controls = new ArrayList<>();
    private final List<String> upgrades;
    private final ItemStack matter;
    private static Identifier texture(String file) {
        return Identifier.fromNamespaceAndPath("ic2","textures/gui/"+file+".png");
    }
    private static Component label(String key,Object... args) {
        return Component.translatable("gui.ic2.matter."+key,args);
    }

    public MatterScreen(MatterMenu menu, Inventory player, Component title) {
        super(menu,player,title,176,menu.layout.height());
        upgrades = MatterLayout.upgrades(menu.layout.name());
        matter = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("ic2:matter")));
        background = switch (menu.layout.name()) {
            case GENERATOR -> texture("guimatter");
            case STORAGE -> texture("guipatternstorage");
            case SCANNER -> texture("guiscanner");
            case REPLICATOR -> texture("guireplicator");
            case BENCH -> texture("guibatchcrafter");
            default -> COMMON;
        };
    }

    @Override protected void init() {
        super.init();
        controls.clear();
        for (var spec : menu.layout.buttons()) controls.add(addRenderableWidget(new Control(spec)));
    }
    @Override protected void containerTick() {
        super.containerTick();
        for (var control : controls) control.refresh();
    }

    private final class Control extends Button {
        final MatterLayout.Button spec;
        Control(MatterLayout.Button spec) {
            super(leftPos+spec.x(),topPos+spec.y(),spec.width(),spec.height(),label(spec.label()),button -> {
                if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId,spec.event());
            }, DEFAULT_NARRATION);
            this.spec = spec;
            setTooltip(Tooltip.create(getMessage()));
            refresh();
        }
        void refresh() {
            active = menu.enabled(spec.event()) && minecraft.player != null && !minecraft.player.isSpectator();
            visible = !menu.layout.name().equals(SCANNER) || active;
        }
        @Override protected void extractContents(GuiGraphicsExtractor g) {
            if (menu.layout.name().equals(SCANNER))
                region(g,background,spec.x(),spec.y(),176,spec.event() == 0 ? 57 : 69,getWidth(),getHeight());
            if (over(g,spec.x(),spec.y(),getWidth(),getHeight())) g.fill(getX(),getY(),getX()+getWidth(),getY()+getHeight(),0x70ffffff);
        }
    }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {
        boolean scanner=menu.layout.name().equals(SCANNER);
        int width=Math.min(font.width(title),scanner ? 86 : 126);
        int x=(imageWidth-width)/2;
        fit(g,title,scanner ? Math.min(x,101-width) : x,6,width,INK);
        if (menu.layout.name().equals(MASS)) g.text(font,playerInventoryTitle,8,73,INK,false);
    }

    // Keep translated labels legible in the fixed-width IC2 artwork. User-supplied names also have a tooltip.
    private void fit(GuiGraphicsExtractor g,Component text,int x,int y,int width,int color) {
        int length=font.width(text);
        if (length<=width) {
            g.text(font,text,x,y,color,false);
            return;
        }
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(x,y);
        pose.scale(width/(float)length,1f);
        g.text(font,text,0,0,color,false);
        pose.popMatrix();
    }
    private void text(GuiGraphicsExtractor g,Component label,int x,int y,int width,int color) {
        String value=label.getString();
        int limit=width*3/2;
        if (font.width(value)>limit) value=font.plainSubstrByWidth(value,limit-font.width("…"))+"…";
        fit(g,Component.literal(value),leftPos+x,topPos+y,width,color);
        if (font.width(label)>width) tip(g,x,y,width,9,label);
    }
    private void region(GuiGraphicsExtractor g,Identifier texture,int x,int y,int u,int v,int width,int height) {
        if (width > 0 && height > 0) g.blit(GuiPipeline.TEXTURED,texture,leftPos+x,topPos+y,u,v,width,height,256,256);
    }
    private boolean over(GuiGraphicsExtractor g,int x,int y,int w,int h) {
        return isHovering(x,y,w,h,g.mouseX(),g.mouseY());
    }
    private void tip(GuiGraphicsExtractor g,int x,int y,int w,int h,Component value) {
        if (over(g,x,y,w,h)) g.setTooltipForNextFrame(value,g.mouseX(),g.mouseY());
    }

    private int scaled(Field value,Field max,int length) {
        return Math.clamp((long)length*menu.value(value)/Math.max(1,menu.value(max)),0,length);
    }
    private void bolt(GuiGraphicsExtractor g,int x,int y) {
        int h = scaled(EU,CAPACITY,13);
        region(g,COMMON,x-4,y-1,96,64,16,16);
        region(g,COMMON,x,y+13-h,116,78-h,7,h);
        tip(g,x-4,y-1,16,16,Component.literal(menu.value(EU)+" / "+menu.value(CAPACITY)+" EU"));
    }
    private void tank(GuiGraphicsExtractor g,int x,int y,int capacity) {
        int amount = menu.value(TANK);
        MachineTank.draw(g,leftPos+x,topPos+y,"ic2:uu_matter",amount,capacity);
        if (over(g,x,y,20,55)) g.setComponentTooltipForNextFrame(font,List.of(
                amount == 0 ? Component.translatable("gui.ic2.canner.empty") : MachineTank.name("ic2:uu_matter"),
                Component.literal(amount+" / "+capacity+" mB")),g.mouseX(),g.mouseY());
    }

    private void generator(GuiGraphicsExtractor g) {
        tank(g,96,22,8000);
        text(g,label("progress"),8,22,82,INK);
        g.text(font,scaled(EU,CAPACITY,100)+"%",leftPos+18,topPos+31,INK,false);
        tip(g,8,22,62,18,Component.literal(menu.value(EU)+" / "+menu.value(CAPACITY)+" EU"));
        if (menu.value(SCRAP) > 0) {
            text(g,label("amplifier"),8,46,62,INK);
            g.text(font,""+menu.value(SCRAP),leftPos+8,topPos+58,INK,false);
        }
        if (menu.layout.cells().size() > 7) region(g,COMMON,71,60,103,7,18,18);
    }

    private void mass(GuiGraphicsExtractor g) {
        // The mass fabricator is a dynamic panel. The sole discharge slot is dev-only in the guidef.
        for (int y=-16; y<imageHeight+16; ) {
            int h = y==imageHeight-16 ? 32 : Math.min(32,imageHeight-16-y);
            for (int x=-16; x<imageWidth+16; ) {
                int w = x==imageWidth-16 ? 32 : Math.min(32,imageWidth-16-x);
                region(g,COMMON,x,y,x<0 ? 0 : x==imageWidth-16 ? 64 : 32,
                        y<0 ? 0 : y==imageHeight-16 ? 64 : 32,w,h);
                x += w;
            }
            y += h;
        }
        for (int i=0; i<36; i++) region(g,COMMON,7+i%9*18,83+i/9*18+(i>=27 ? 4 : 0),103,7,18,18);
        for (var cell : menu.layout.cells()) {
            if (cell.group() == Group.OUTPUT) region(g,COMMON,cell.x()-5,cell.y()-5,99,35,26,26);
            else if (cell.group() != Group.DISCHARGE) region(g,COMMON,cell.x()-1,cell.y()-1,103,7,18,18);
        }
        bolt(g,119,46);
        text(g,label("energy",scaled(EU,CAPACITY,100)),18,22,90,INK);
        text(g,label("scrap",scaled(PROGRESS,TARGET,100)),18,34,90,INK);
        if (menu.value(SCRAP)>0) {
            text(g,label("amplifier"),18,46,90,INK);
            g.text(font,""+menu.value(SCRAP),leftPos+18,topPos+58,INK,false);
        }
    }

    private ItemStack preview() {
        int id = menu.value(ITEM);
        var item = id <= 0 ? null : BuiltInRegistries.ITEM.byId(id);
        return item == null ? ItemStack.EMPTY : new ItemStack(item,Math.clamp(menu.value(COUNT),1,64));
    }
    private void icon(GuiGraphicsExtractor g,ItemStack item,int x,int y) {
        if (item.isEmpty()) return;
        g.item(item,leftPos+x,topPos+y);
        g.itemDecorations(font,item,leftPos+x,topPos+y);
        tip(g,x,y,16,16,item.getHoverName());
    }
    private String uu() {
        double amount = Float.intBitsToFloat(menu.value(COST));
        if (!Double.isFinite(amount)) return "∞ B";
        String suffix = amount < 1 ? " µB" : amount < 1000 ? " mB" : " B";
        if (amount < 1) amount *= 1000;
        else if (amount >= 1000) amount /= 1000;
        var format = new java.text.DecimalFormat("0.###", java.text.DecimalFormatSymbols.getInstance(Locale.ROOT));
        return format.format(amount)+suffix;
    }

    private void scanner(GuiGraphicsExtractor g) {
        bolt(g,12,25);
        int progress = menu.value(PROGRESS);
        region(g,background,30,20,176,14,66*(100*progress%DURATION)/DURATION,43);
        text(g,label("scan5").copy().append(":"),105,6,63,INK);
        var state = Scan.values()[Math.clamp(menu.value(STATE),0,Scan.values().length-1)];
        String message = switch (state) {
            case IDLE -> "idle";
            case SCANNING -> "scan1";
            case COMPLETED, FAILED -> "scan4";
            case NO_STORAGE -> "scan2";
            case NO_ENERGY -> "scan3";
            case TRANSFER_ERROR -> "scan7";
            case ALREADY_RECORDED -> "scan8";
        };
        int color = switch (state) {
            case IDLE, NO_STORAGE -> YELLOW;
            case SCANNING, COMPLETED, FAILED -> GREEN;
            default -> RED;
        };
        text(g,label(message),10,69,state == Scan.SCANNING ? 110 : 137,color);
        if (state == Scan.SCANNING) g.text(font,scaled(PROGRESS,TARGET,100)+"%",leftPos+125,topPos+69,GREEN,false);
        if (state == Scan.FAILED) text(g,label("scan6"),110,30,56,RED);
        if (state == Scan.COMPLETED || state == Scan.TRANSFER_ERROR) {
            text(g,Component.literal(uu()+" UUM"),105,25,62,-1);
            g.text(font,"0 EU",leftPos+105,topPos+36,-1,false);
            tip(g,102,21,66,24,preview().getHoverName());
        }
    }

    private void storage(GuiGraphicsExtractor g) {
        int size = menu.value(SIZE);
        String index = Math.min(menu.value(INDEX)+1,size)+" / "+size;
        g.text(font,index,leftPos+(imageWidth-font.width(index))/2,topPos+30,INK,false);
        text(g,label("name"),10,48,69,-1);
        text(g,label("uu"),10,59,69,-1);
        text(g,label("eu"),10,70,69,-1);
        ItemStack item = preview();
        if (item.isEmpty()) return;
        text(g,item.getHoverName(),80,48,87,-1);
        text(g,Component.literal(uu()),80,59,87,-1);
        g.text(font,"0 EU",leftPos+80,topPos+70,-1,false);
        icon(g,item,152,29);
    }

    private void replicate(GuiGraphicsExtractor g) {
        bolt(g,136,84);
        tank(g,27,30,16000);
        ItemStack item = preview();
        icon(g,item,91,17);
        if (!item.isEmpty() && over(g,91,17,16,16))
            g.setComponentTooltipForNextFrame(font,List.of(item.getHoverName(),Component.literal(uu()+" · 0 EU")),
                    g.mouseX(),g.mouseY());
        int mode = menu.value(MODE);
        if (mode == 0) text(g,label("waiting"),53,40,88,YELLOW);
        else text(g,Component.literal("UU:"+menu.value(PROGRESS)+"%  EU:0%  "+(mode==1 ? ">" : ">>")),53,40,88,GREEN);
    }

    private void bench(GuiGraphicsExtractor g) {
        bolt(g,12,45);
        region(g,COMMON,85,35,160,0,32,16);
        region(g,COMMON,90,35,165,16,scaled(PROGRESS,TARGET,22),15);
        tip(g,90,35,22,15,Component.literal(menu.value(PROGRESS)+" / "+menu.value(TARGET)+" t"));
        icon(g,preview(),94,14);
        for (int i=0; i<9; i++) {
            int x = 30+i%3*18, y = 17+i/3*18;
            if ((menu.value(MASK) & 1<<i) != 0) g.item(matter,leftPos+x,topPos+y);
            tip(g,x,y,16,16,label("stencil"));
        }
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        if (background != COMMON) region(g,background,0,0,0,0,imageWidth,imageHeight);
        switch (menu.layout.name()) {
            case GENERATOR -> generator(g);
            case MASS -> mass(g);
            case STORAGE -> storage(g);
            case SCANNER -> scanner(g);
            case REPLICATOR -> replicate(g);
            case BENCH -> bench(g);
        }
        if (!upgrades.isEmpty()) {
            region(g,INFO,3,3,0,0,10,10);
            if (over(g,0,0,13,13)) {
                var lines = new ArrayList<Component>();
                lines.add(Component.translatable("gui.ic2.compatible_upgrades"));
                for (String upgrade : upgrades) lines.add(Component.translatable("item.ic2."+upgrade));
                g.setComponentTooltipForNextFrame(font,lines,g.mouseX(),g.mouseY());
            }
        }
    }
}
