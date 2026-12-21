package ic2.port.client;

import dev.architectury.registry.client.gui.MenuScreenRegistry;
import ic2.port.MachineMenu;
import ic2.port.logic.GaugeUnits;
import ic2.port.logic.Guidef;
import ic2.port.transport.TankItem;
import ic2.port.logic.MachineCanner;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Slot coordinates and gauges come from the same guidef as the server's menu. */
public final class MachineScreen extends IndustrialScreen<MachineMenu> {
    private static final Identifier COMMON = texture("common");
    private static final Identifier INFO = texture("infobutton");
    private static final Identifier CANNER = texture("guicanner");
    private static final Identifier BOTTLER = texture("guibottler");
    private static final Identifier SOLID_ARROW = texture("overlay/canner_arrow");
    private static final Identifier INDUCTION_INPUT = texture("overlay/induction_furnace_input");
    private static final Identifier INDUCTION_OUTPUT = texture("overlay/induction_furnace_output");
    private static final Identifier WASHER = texture("guiorewashingplant");
    private static final Identifier CUTTER = texture("guiblockcutter");
    private static final Identifier CENTRIFUGE = texture("guitermalcentrifuge");
    private static final Identifier STORAGE = texture("guielectricblock");
    private static final Identifier HEATER = texture("guielectricheatgenerator");
    private static final Identifier FORMER = texture("guimetalformer");
    private static final int INK = 0xff404040;
    private ModeButton mode;
    private CannerButton cannerMode, swap;
    private ExperienceButton xp;
    private final java.util.List<String> upgrades;

    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("ic2", "textures/gui/" + name + ".png");
    }
    public static void register() {
        ic2.port.boats.BoatClient.register();
        ic2.port.dynamite.DynamiteClient.register();
        ic2.port.matter.MatterMenu.type.listen(type -> MenuScreenRegistry.registerScreenFactory(type, MatterScreen::new));
        ic2.port.devices.WorkbenchMenu.type.listen(type -> MenuScreenRegistry.registerScreenFactory(type, WorkbenchScreen::new));
        ic2.port.legacydevices.TerminalMenu.type.listen(type -> MenuScreenRegistry.registerScreenFactory(type, TerminalScreen::new));
        ic2.port.devices.SafeRenderer.register();
        ic2.port.devices.ChargeRenderer.register();
        ic2.port.devices.DeviceMenu.type.listen(type -> MenuScreenRegistry.registerScreenFactory(type, DeviceScreen::new));
        MachineMenu.type.listen(type -> MenuScreenRegistry.registerScreenFactory(type, MachineScreen::new));
    }
    private MachineScreen(MachineMenu menu, Inventory player, Component name) {
        super(menu, player, name, 176, menu.layout.height());
        upgrades = menu.compatibleUpgrades();
    }
    @Override protected void init() {
        super.init();
        if (menu.name.equals("metal_former")) mode = addRenderableWidget(new ModeButton(65,53));
        if (menu.name.equals("batbox")) mode = addRenderableWidget(new ModeButton(152,4));
        if (menu.name.equals("canner")) {
            cannerMode = addRenderableWidget(new CannerButton(false));
            swap = addRenderableWidget(new CannerButton(true));
        }
        if (menu.name.equals("iron_furnace") || menu.name.equals("electric_furnace")) {
            for (var widget : menu.layout.widgets())
                if (widget.type().equals("button") && widget.event().equals("0"))
                    xp = addRenderableWidget(new ExperienceButton(widget));
        }
    }

    private final class ExperienceButton extends Button {
        private final ItemStack icon = new ItemStack(Items.EXPERIENCE_BOTTLE);
        private int previous = -1;

        ExperienceButton(Guidef.Widget spec) {
            super(leftPos+spec.x(),topPos+spec.y(),spec.width(),spec.height(),Component.empty(),button -> {
                if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId,0);
            }, DEFAULT_NARRATION);
            refresh();
        }
        void refresh() {
            active = menu.value(11) == 0 && minecraft.player != null && !minecraft.player.isSpectator();
            int amount = menu.value(MachineMenu.XP);
            if (amount == previous) return;
            previous = amount;
            var text = Component.translatable("gui.ic2.furnace.xp");
            if (amount > 0) text.append(" · "+amount+" XP");
            setMessage(text);
            setTooltip(Tooltip.create(text));
        }
        @Override protected void extractContents(GuiGraphicsExtractor g) {
            extractDefaultSprite(g);
            g.item(icon,getX()+2,getY()+2);
        }
    }

    private void cannerClick(boolean swap, int direction) {
        if (minecraft.gameMode == null) return;
        int event = swap ? MachineCanner.SWAP : Math.floorMod(menu.value(5)+direction,4);
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId,event);
    }

    private final class CannerButton extends Button {
        private final boolean switchTanks;
        private int last = -1;

        CannerButton(boolean switchTanks) {
            super(leftPos+(switchTanks?77:63),topPos+(switchTanks?64:81),switchTanks?22:50,switchTanks?13:14,
                    Component.empty(),button -> cannerClick(switchTanks,1),DEFAULT_NARRATION);
            this.switchTanks = switchTanks;
            refresh();
        }

        void refresh() {
            boolean busy = switchTanks && menu.value(2) != 0;
            active = !busy && menu.value(11) == 0 && minecraft.player != null && !minecraft.player.isSpectator();
            int current = switchTanks ? (busy ? 1 : 0) : menu.value(5);
            if (current == last) return;
            last = current;
            var label = Component.translatable("gui.ic2.canner."+(switchTanks ? "swap" : "mode."+current));
            setMessage(label);
            setTooltip(Tooltip.create(label));
        }

        @Override protected boolean isValidClickButton(MouseButtonInfo button) {
            return super.isValidClickButton(button) || !switchTanks && button.isRightMouse();
        }
        @Override public void onClick(MouseButtonEvent event, boolean doubleClick) {
            if (!switchTanks && event.isRightMouse()) cannerClick(false,-1);
            else super.onClick(event,doubleClick);
        }
        @Override protected void extractContents(GuiGraphicsExtractor g) {
            // The double arrow for swapping the tanks is part of the original background.
            if (!switchTanks) region(g,CANNER,63,81,176,18+14*menu.value(5),50,14);
            if (!active || isHovered() || isFocused())
                g.fill(getX(),getY(),getX()+getWidth(),getY()+getHeight(),active ? 0x80ffffff : 0x55000000);
        }
    }

    private final class ModeButton extends Button {
        private int current = -1;
        private ItemStack icon = ItemStack.EMPTY;

        ModeButton(int x, int y) {
            super(leftPos+x, topPos+y, 20, 20, Component.empty(), button -> {
                if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 0);
            }, DEFAULT_NARRATION);
            refresh();
        }
        void refresh() {
            active = menu.value(11) == 0 && minecraft.player != null && !minecraft.player.isSpectator();
            int value = menu.value(5);
            if (value == current) return;
            current = value;
            if (menu.name.equals("batbox")) {
                icon = new ItemStack(Items.REDSTONE);
                setMessage(Component.translatable("gui.ic2.batbox.mode." + value));
            } else {
                String item = switch (value) {
                    case 1 -> "forge_hammer";
                    case 2 -> "cutter";
                    default -> "copper_cable";
                };
                icon = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("ic2", item)));
                setMessage(Component.translatable("gui.ic2.metal_former." + value));
            }
            setTooltip(Tooltip.create(getMessage()));
        }
        @Override protected void extractContents(GuiGraphicsExtractor g) {
            extractDefaultSprite(g);
            g.item(icon, getX()+2, getY()+2);
        }
    }

    @Override protected void containerTick() {
        super.containerTick();
        if (mode != null) mode.refresh();
        if (xp != null) xp.refresh();
        if (cannerMode != null) {
            cannerMode.refresh();
            swap.refresh();
        }
    }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {
        int available = menu.name.equals("batbox") ? 124 : 126;
        int width = Math.min(available, font.width(title));
        fit(g,title,(imageWidth-width)/2,6,width,INK);
        if (menu.layout.inventoryTitle())
            g.text(font,playerInventoryTitle,menu.layout.inventoryX(),menu.layout.inventoryY()-11,INK,false);
    }

    // Preserve full labels at the original anchors, including Russian at the default 26.4 font size.
    private void fit(GuiGraphicsExtractor g, Component label, int x, int y, int width, int color) {
        int size = font.width(label);
        if (size <= width) {
            g.text(font,label,x,y,color,false);
            return;
        }
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x,y);
        pose.scale(width/(float)size,1);
        g.text(font,label,0,0,color,false);
        pose.popMatrix();
    }

    private void region(GuiGraphicsExtractor g, Identifier texture, int x, int y, int u, int v, int w, int h) {
        if (w>0 && h>0) g.blit(GuiPipeline.TEXTURED, texture, leftPos+x,topPos+y,u,v,w,h,256,256);
    }

    private void panel(GuiGraphicsExtractor g) {
        // The outermost 16 pixels in GuiDefaultBackground include a transparent margin.
        for (int y = -16; y < imageHeight+16;) {
            int h = y == imageHeight-16 ? 32 : Math.min(32,imageHeight-16-y);
            int v = y < 0 ? 0 : y==imageHeight-16 ? 64 : 32;
            for (int x = -16; x < imageWidth+16;) {
                int w = x == imageWidth-16 ? 32 : Math.min(32,imageWidth-16-x);
                int u = x < 0 ? 0 : x==imageWidth-16 ? 64 : 32;
                region(g,COMMON,x,y,u,v,w,h);
                x+=w;
            }
            y+=h;
        }
        int x = menu.layout.inventoryX()-1, y = menu.layout.inventoryY()-1;
        for (int i=0;i<36;i++)
            region(g, COMMON, x+i%9*18, y+i/9*18+(i>=27 ? 4:0),103,7,18,18);
        if (menu.name.equals("centrifuge")) region(g,CENTRIFUGE,40,18,40,18,80,60);
        if (menu.name.equals("ore_washing_plant")) region(g,WASHER,37,16,37,16,87,63);
        if (menu.name.equals("induction_furnace")) {
            g.blit(GuiPipeline.TEXTURED,INDUCTION_INPUT,leftPos+42,topPos+16,0,0,34,18,34,18);
            g.blit(GuiPipeline.TEXTURED,INDUCTION_OUTPUT,leftPos+110,topPos+30,0,0,38,26,38,26);
            g.text(font,Component.translatable("gui.ic2.processing.heat"),leftPos+10,topPos+36,INK,false);
            g.text(font,menu.value(6)/100+"%",leftPos+10,topPos+46,INK,false);
        }
        if (menu.name.equals("solid_canner"))
            g.blit(GuiPipeline.TEXTURED,SOLID_ARROW,leftPos+54,topPos+35,0,0,12,18,16,32);
        for (var slot : menu.layout.cells()) {
            if (slot.large()) region(g,COMMON,slot.x()-5,slot.y()-5,99,35,26,26);
            else if (!slot.style().equals("plain")) region(g,COMMON,slot.x()-1,slot.y()-1,103,7,18,18);
        }
    }

    private int scaled(int value, int maximum, int length) {
        return maximum <= 0 ? 0 : Math.clamp(Math.round((double)value * length / maximum),0,length);
    }
    private void vertical(GuiGraphicsExtractor g,int x,int y,int u,int v,int w,int h,int value,int max) {
        GaugeRenderer.fill(g,COMMON,leftPos+x,topPos+y,u,v,w,h,value,max,true);
    }

    private void horizontal(GuiGraphicsExtractor g,Identifier texture,int x,int y,int u,int v,int w,int h,int value,int max) {
        GaugeRenderer.fill(g,texture,leftPos+x,topPos+y,u,v,w,h,value,max,false);
    }

    private boolean hovered(GuiGraphicsExtractor g, int x,int y,int w,int h) {
        return isHovering(x,y,w,h,g.mouseX(),g.mouseY());
    }
    private void tip(GuiGraphicsExtractor g, int x,int y,int w,int h, Component text) {
        if (hovered(g,x,y,w,h)) g.setTooltipForNextFrame(text,g.mouseX(),g.mouseY());
    }

    private void energy(GuiGraphicsExtractor g, int x, int y, boolean bar) {
        int eu=menu.value(0), capacity=menu.value(1);
        if (bar) {
            region(g,COMMON,x-4,y-11,128,0,32,32);
            horizontal(g,COMMON,x,y,132,43,24,9,eu,capacity);
        } else {
            region(g,COMMON,x-4,y-1,96,64,16,16);
            vertical(g,x,y,116,65,7,13,eu,capacity);
        }
        if (hovered(g,x,y,bar ? 24 : 7,bar ? 9 : 13))
            g.setTooltipForNextFrame(Component.literal(GaugeUnits.energy(eu,capacity)),g.mouseX(),g.mouseY());
    }

    private void arrow(GuiGraphicsExtractor g, int x, int y, int u, int v, int bgU,int bgV,int w,int h) {
        region(g, COMMON,x-5,y-(h==11?3:0),bgU,bgV,32,16);
        horizontal(g,COMMON,x,y,u,v,w,h,menu.value(2),menu.value(3));
    }

    private void gauge(GuiGraphicsExtractor g, Guidef.Widget gauge) {
        int x=gauge.x(), y=gauge.y(), work=menu.value(2), total=menu.value(3);
        switch (gauge.style()) {
            case "fuel" -> {
                region(g,COMMON,x,y,96,80,16,16);
                vertical(g,x,y,112,80,13,13,menu.value(4),menu.value(9));
            }
            case "progresscrush" -> arrow(g,x,y,165,52,160,32,21,11);
            case "progresstriangle" -> arrow(g,x,y,165,80,160,64,22,15);
            case "progressdrop" -> arrow(g,x,y,165,112,160,96,22,15);
            case "progressrecycler" -> arrow(g,x,y,133,80,128,64,18,15);
            case "progressarrow" -> arrow(g,x,y,165,16,160,0,22,15);
            case "progressmetalformer" -> {
                // GuiMetalFormer shifts the arrow one pixel above the XML fallback.
                region(g,COMMON,x-8,y-4,192,0,64,16);
                horizontal(g,COMMON,x,y-1,200,19,46,9,work,total);
            }
            case "progressorewasher" -> {
                region(g,WASHER,x-1,y-1,102,38,20,19);
                horizontal(g,WASHER,x,y,177,118,18,18,work,total);
            }
            case "progresscentrifuge" -> {
                region(g,COMMON,x-1,y-1,246,32,5,30);
                vertical(g,x,y,252,33,3,28,work,total);
            }
            case "heatcentrifuge" -> {
                int max=menu.value(MachineMenu.WORK_HEAT);
                if (max <= 0) max = menu.name.equals("blast_furnace") ? 50000 : 5000;
                region(g,COMMON,x-1,y-1,224,47,22,6);
                horizontal(g,COMMON,x,y,225,54,20,4,menu.value(6),max);
            }
            case "progressblockcutter" -> {
                region(g,CUTTER,x,y,55,33,46,17);
                horizontal(g,CUTTER,x,y,176,15,46,17,work,total);
                if (menu.value(12) != 0) {
                    region(g,CUTTER,63,54,176,34,30,26);
                    tip(g,63,54,30,26,Component.translatable("gui.ic2.weak_blade"));
                }
            }
        }
    }

    private void fluids(GuiGraphicsExtractor g, Guidef.Widget widget) {
        int x=widget.x(), y=widget.y(), amount=menu.value(7);
        boolean air = widget.type().equals("fluidslot");
        if (air) {
            region(g,COMMON,x,y,8,160,18,18);
            if (amount > 0) MachineTank.drawFluid(g,leftPos+x+1,topPos+y+1,16,16,"ic2:air");
        } else {
            MachineTank.draw(g,leftPos+x,topPos+y,"minecraft:water",amount);
        }
        if (air) {
            if (hovered(g,x,y,18,18))
                g.setComponentTooltipForNextFrame(font,java.util.List.of(
                        amount > 0 ? Component.translatable("gui.ic2.air") : Component.literal("No Fluid"),
                        Component.literal("Amount: "+amount+" ").append(Component.translatable("gui.ic2.millibucket")),
                        Component.literal("Type: "+(amount > 0 ? "Gas" : "Not Available"))),g.mouseX(),g.mouseY());
        } else tankTip(g,x,y,"minecraft:water",amount);
    }

    private void tankTip(GuiGraphicsExtractor g,int x,int y,String fluid,int amount) {
        if (hovered(g,x,y,20,55))
            g.setTooltipForNextFrame(amount <= 0 ? Component.translatable("gui.ic2.canner.empty")
                    : MachineTank.name(fluid).copy().append(": "+amount+" ").append(Component.translatable("gui.ic2.millibucket")),
                    g.mouseX(),g.mouseY());
    }

    private void storage(GuiGraphicsExtractor g) {
        region(g,STORAGE,0,0,0,0,176,196);
        energy(g,79,38,true);
        g.text(font,Component.translatable("gui.ic2.armor"),leftPos+8,topPos+73,INK,false);
        fit(g,Component.translatable("gui.ic2.level"),leftPos+79,topPos+25,90,INK);
        g.text(font," "+menu.value(0),leftPos+110,topPos+35,INK,false);
        g.text(font,"/"+menu.value(1),leftPos+110,topPos+45,INK,false);
        fit(g,Component.translatable("gui.ic2.output",32),leftPos+85,topPos+60,84,INK);
    }

    private void heater(GuiGraphicsExtractor g) {
        region(g,HEATER,0,0,0,0,176,166);
        energy(g,12,44,false);
        int max = 0;
        for (var slot : menu.layout.cells())
            if (slot.group().equals("coil") && !menu.machineStack(slot.slot()).isEmpty()) max += 10;
        var text = Component.translatable("gui.ic2.heat_max",menu.value(10),max);
        fit(g,text,leftPos+34+(109-Math.min(109,font.width(text)))/2,topPos+69,109,0xff57c4da);
        tip(g,43,26,90,36,Component.translatable("gui.ic2.coil_tip"));
        tip(g,34,66,109,13,Component.translatable("gui.ic2.heat_output"));
    }

    private void cannerTank(GuiGraphicsExtractor g, boolean output) {
        int x = output ? 117 : 39;
        String fluid = TankItem.fluid(menu.value(output ? MachineMenu.OUTPUT_ID : MachineMenu.INPUT_ID));
        int amount = menu.value(output ? MachineMenu.OUTPUT_VOLUME : MachineMenu.INPUT_VOLUME);
        MachineTank.draw(g,leftPos+x,topPos+42,fluid,amount);
        tankTip(g,x,42,fluid,amount);
    }

    private void bottler(GuiGraphicsExtractor g) {
        region(g,BOTTLER,0,0,0,0,176,184);
        energy(g,12,35,false);
        int progress = scaled(menu.value(2),menu.value(3),16);
        region(g,BOTTLER,61,36,198,0,progress,13);
        region(g,BOTTLER,61,73,198,0,progress,13);
        region(g,BOTTLER,99,55,198,0,progress,13);
        int amount = menu.value(MachineMenu.INPUT_VOLUME);
        String fluid = TankItem.fluid(menu.value(MachineMenu.INPUT_ID));
        MachineTank.draw(g,leftPos+78,topPos+34,fluid,amount);
        tankTip(g,78,34,fluid,amount);
    }

    private void canner(GuiGraphicsExtractor g) {
        region(g,CANNER,0,0,0,0,176,184);
        int operation = menu.value(5);
        if (operation == MachineCanner.SOLID || operation == MachineCanner.EMPTY) region(g,CANNER,59,53,3,4,9,18);
        if (operation == MachineCanner.SOLID || operation == MachineCanner.FILL) region(g,CANNER,99,53,3,4,18,23);
        if (operation == MachineCanner.EMPTY || operation == MachineCanner.FILL) region(g,CANNER,71,43,196,0,26,18);
        energy(g,12,62,false);
        region(g,CANNER,74,22,233,0,scaled(menu.value(2),menu.value(3),23),14);
        cannerTank(g,false);
        cannerTank(g,true);
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        switch (menu.name) {
            case "batbox" -> storage(g);
            case "electric_heat_generator" -> heater(g);
            case "metal_former" -> region(g,FORMER,0,0,0,0,176,166);
            case "canner" -> canner(g);
            case "fluid_bottler" -> bottler(g);
            default -> panel(g);
        }
        for (var widget : menu.layout.widgets()) {
            switch (widget.type()) {
                case "energygauge" -> energy(g,widget.x(),widget.y(),widget.style().equals("bar"));
                case "gauge" -> gauge(g,widget);
                case "fluidtank","fluidslot" -> fluids(g,widget);
            }
        }
        if (menu.name.equals("blast_furnace"))
            g.text(font,Component.translatable("gui.ic2.heat"),leftPos+14,topPos+24,INK,false);
        if (!upgrades.isEmpty()) {
            region(g,INFO,3,3,0,0,10,10);
            if (hovered(g,0,0,13,13)) {
                var labels = new java.util.ArrayList<Component>();
                labels.add(Component.translatable("gui.ic2.compatible_upgrades"));
                for (var name : upgrades) labels.add(Component.translatable("item.ic2."+name));
                g.setComponentTooltipForNextFrame(font,labels,g.mouseX(),g.mouseY());
            }
        }
        if (font.width(title) > 126) tip(g,22,4,132,11,title);
        for (var slot : menu.layout.cells())
            if ((slot.group().equals("cutterInputSlot") || slot.group().equals("recovery"))
                    && menu.machineStack(slot.slot()).isEmpty() && hovered(g,slot.x(),slot.y(),16,16))
                g.setTooltipForNextFrame(Component.translatable("gui.ic2.slot."+slot.group()),g.mouseX(),g.mouseY());
    }
}
