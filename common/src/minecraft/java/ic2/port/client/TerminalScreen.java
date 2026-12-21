package ic2.port.client;

import ic2.port.legacydevices.TerminalMenu;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Original 2.8.222 scrollable terminal. Its wrench edits this window's local demonstration list. */
public final class TerminalScreen extends IndustrialScreen<TerminalMenu> {
    private static final Identifier GUI=Identifier.parse("ic2:textures/gui/gui_trading_terminal.png");
    private static final Identifier INFO=Identifier.parse("ic2:textures/gui/infobutton.png");
    private static final int ROW=11, HEIGHT=99;
    private final ItemStack wrench=new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("ic2:wrench")));
    private int size,scroll,offset,selected;
    private boolean dragging;

    public TerminalScreen(TerminalMenu menu,Inventory inv,Component title) {
        super(menu,inv,title,176,227);
    }

    private int maximum() { return Math.max(0,size*ROW-(HEIGHT-1)); }
    private int thumb() { return Math.clamp(2*HEIGHT-2-size*ROW,1,HEIGHT-2); }
    private int thumbPosition() { return 21+(int)((long)scroll*(HEIGHT-2-thumb())/Math.max(1,maximum())); }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {
        g.text(font,title,(imageWidth-font.width(title))/2,8,0xff404040,false);
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        int x=leftPos,y=topPos;
        g.blit(GuiPipeline.TEXTURED,GUI,x,y,0,0,176,227,256,256);
        g.blit(GuiPipeline.TEXTURED,INFO,x+3,y+3,0,0,10,10,256,256);
        g.item(wrench,x+156,y+4);
        var module=menu.slots.get(TerminalMenu.MODULE).getItem();
        if (isHovering(3,3,10,10,g.mouseX(),g.mouseY()))
            g.setComponentTooltipForNextFrame(font,List.of(Component.translatable("gui.ic2.compatible_upgrades"),
                    Component.translatable("item.ic2.remote_interface_upgrade")),g.mouseX(),g.mouseY());
        if (isHovering(156,4,16,16,g.mouseX(),g.mouseY()))
            g.setComponentTooltipForNextFrame(font,List.of(Component.translatable("gui.ic2.trading_terminal.settings"),
                    Component.translatable("gui.ic2.device.terminal_range",module.isEmpty() ? 512 : 1024),
                    Component.translatable("gui.ic2.device.terminal_module",module.getCount())),g.mouseX(),g.mouseY());
        g.fill(x+4,y+20,x+172,y+119,0xff000000);
        g.fill(x+5,y+21,x+165,y+118,0xffa0a0a0);
        g.fill(x+166,y+21,x+171,y+118,0xffa0a0a0);
        g.fill(x+166,y+thumbPosition(),x+171,y+thumbPosition()+thumb(),0xff000000);
        g.enableScissor(x+5,y+21,x+165,y+118);
        for (int i=scroll/ROW; i<size && i*ROW-scroll<HEIGHT; i++) {
            int top=y+22+i*ROW-scroll;
            if (selected==i+1) g.fill(x+5,top-1,x+165,top+9,0xff5b687a);
            g.text(font,Component.translatable("gui.ic2.trading_terminal.trader",i+1),x+7,top,0xffffffff,false);
            g.fill(x+5,top+9,x+165,top+10,0xff000000);
        }
        g.disableScissor();
    }

    @Override public boolean mouseClicked(MouseButtonEvent event,boolean twice) {
        int x=(int)event.x()-leftPos,y=(int)event.y()-topPos;
        if (x>=156 && x<172 && y>=4 && y<20) {
            if (event.hasShiftDown() && event.isLeftMouse()) {
                if (minecraft.gameMode!=null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId,0);
            } else if (event.isLeftMouse() && size<Integer.MAX_VALUE/ROW-1) size++;
            else if (event.isRightMouse() && size>0) size--;
            if (selected>size) selected=0;
            scroll=Math.min(scroll,maximum());
            return true;
        }
        if (x>=5 && x<165 && y>=21 && y<118) {
            int i=(scroll+y-20)/ROW;
            selected=i<size ? i+1 : 0;
            return true;
        }
        if (x>=166 && x<171 && y>=thumbPosition() && y<thumbPosition()+thumb() && event.isLeftMouse()) {
            dragging=true;
            offset=y-thumbPosition();
            return true;
        }
        return super.mouseClicked(event,twice);
    }
    @Override public boolean mouseDragged(MouseButtonEvent event,double dx,double dy) {
        if (!dragging) return super.mouseDragged(event,dx,dy);
        int travel=HEIGHT-2-thumb();
        if (travel>0)
            scroll=Math.clamp(Math.round((event.y()-topPos-offset-21)*maximum()/travel),0,maximum());
        return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (!dragging) return super.mouseReleased(event);
        dragging=false;
        return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if (x<leftPos+4 || x>=leftPos+172 || y<topPos+20 || y>=topPos+119)
            return super.mouseScrolled(x,y,horizontal,vertical);
        scroll=Math.clamp(Math.round(scroll-3*vertical),0,maximum());
        return true;
    }
}
