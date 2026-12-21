package ic2.port.client;

import ic2.port.devices.WorkbenchMenu;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

public final class WorkbenchScreen extends IndustrialScreen<WorkbenchMenu> {
    private static final Identifier GUI = Identifier.parse("ic2:textures/gui/guiindustrialworkbench.png");
    private static final Identifier COMMON = Identifier.parse("ic2:textures/gui/common.png");
    private final List<Shortcut> neighbors = new ArrayList<>();

    public WorkbenchScreen(WorkbenchMenu menu, Inventory player, Component title) {
        super(menu,player,title,194,228);
    }

    @Override protected void init() {
        super.init();
        neighbors.clear();
        var clear = addRenderableWidget(new Button(leftPos+93,topPos+42,16,16,Component.translatable("gui.ic2.workbench.clear"),
                button -> send(WorkbenchMenu.CLEAR), label -> label.get()) {
            @Override protected void extractContents(GuiGraphicsExtractor g) {
                extractDefaultSprite(g);
                g.blit(GuiPipeline.TEXTURED,COMMON,getX()+1,getY()+1,210,47,14,14,256,256);
            }
        });
        clear.setTooltip(Tooltip.create(clear.getMessage()));
        for (int side=0; side<6; side++) neighbors.add(addRenderableWidget(new Shortcut(side)));
    }

    private void send(int event) {
        if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId,event);
    }

    private final class Shortcut extends Button {
        private final int side;
        private ItemStack icon = ItemStack.EMPTY;
        Shortcut(int side) {
            super(leftPos+173,topPos+3+(side+5)%6*18,18,18,Component.empty(),button -> send(side),DEFAULT_NARRATION);
            this.side = side;
            refresh();
        }
        void refresh() {
            var next = menu.neighbor(side);
            active = visible = !next.isEmpty();
            if (ItemStack.matches(icon,next)) return;
            icon = next;
            setMessage(icon.getHoverName());
            setTooltip(Tooltip.create(getMessage().copy().append("\n").append(
                    Component.translatable("gui.ic2.workbench.side."+side).withStyle(ChatFormatting.GRAY))));
        }
        @Override protected void extractContents(GuiGraphicsExtractor g) {
            g.item(icon,getX()+1,getY()+1);
            if (isHovering(173,3+(side+5)%6*18,18,18,g.mouseX(),g.mouseY()))
                g.fill(getX(),getY(),getX()+18,getY()+18,0x70ffffff);
        }
    }

    @Override protected void containerTick() {
        super.containerTick();
        for (var neighbor : neighbors) neighbor.refresh();
    }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {
        g.text(font,title,(imageWidth-font.width(title))/2,6,0xff404040,false);
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        g.blit(GuiPipeline.TEXTURED,GUI,leftPos,topPos,0,0,imageWidth,imageHeight,256,256);
        if (isHovering(173,3,18,108,g.mouseX(),g.mouseY()))
            g.setTooltipForNextFrame(Component.translatable("gui.ic2.workbench.adjacent"),g.mouseX(),g.mouseY());
    }
}
