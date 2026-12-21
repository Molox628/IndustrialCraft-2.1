package ic2probe;

import ic2.port.MachineMenu;
import ic2.port.generation.GeneratorMenu;
import ic2.port.matter.MatterMenu;
import ic2.port.devices.WorkbenchMenu;
import ic2.port.devices.DeviceLayout;
import ic2.port.devices.DeviceMenu;
import ic2.port.matter.MatterLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.component.CustomData;
import static ic2.port.generation.GeneratorMenu.Reading.*;
import static ic2probe.UXProbe.*;

/** Actual screen mouse events, then server/client postconditions in a disposable integrated world. */
final class InteractionProbe {
    private int step,delay;
    private volatile double furnaceXp=Double.NaN;
    private volatile int awarded=-1;
    private static void require(boolean ok,String message) {
        if (!ok) throw new IllegalStateException("Interaction: "+message);
    }
    static void click(Minecraft mc,int x,int y,int button) throws Exception {
        click(mc,x,y,button,true);
    }
    static void click(Minecraft mc,int x,int y,int button,boolean widget) throws Exception {
        mc.setLastInputType(net.minecraft.client.InputType.MOUSE);
        var screen=(AbstractContainerScreen<?>)mc.gui.screen();
        var event=new MouseButtonEvent(GuiSurvey.size(screen,"leftPos")+x,GuiSurvey.size(screen,"topPos")+y,
                new MouseButtonInfo(button==0 ? 1 : 3,0));
        require(button==0 ? event.isLeftMouse() : event.isRightMouse(),"native mouse mapping");
        var window=mc.getWindow();
        double sx=event.x()*window.getScreenWidth()/window.getGuiScaledWidth();
        double sy=event.y()*window.getScreenHeight()/window.getGuiScaledHeight();
        mc.mouseHandler.onMove(window.handle(),sx,sy,0,0);
        var child=screen.getChildAt(event.x(),event.y());
        if (widget) require(child.orElse(null) instanceof net.minecraft.client.gui.components.AbstractButton,"widget "+x+","+y+" in "+screen.getClass().getSimpleName());
        System.out.println("IC2_CLICK "+x+","+y+" "+button+" -> "+child.map(c -> c.getClass().getName()).orElse("direct"));
        mc.mouseHandler.onButton(window.handle(),event.buttonInfo(),1);
        mc.mouseHandler.onButton(window.handle(),event.buttonInfo(),0);
    }
    private static int count(AbstractContainerMenu menu,int first,int end,String name) {
        int amount=0;
        for (int i=first;i<end;i++) {
            var stack=menu.getSlot(i).getItem();
            if (!stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(name)) amount+=stack.getCount();
        }
        return amount;
    }
    private static void input(Minecraft mc,int slot,int mouse,ContainerInput action) {
        mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId,slot,mouse,action,mc.player);
    }
    private static void shift(Minecraft mc,int slot) {
        input(mc,slot,0,ContainerInput.QUICK_MOVE);
    }
    private static void replace(Minecraft mc,String id) {
        mc.player.closeContainer();
        commands(mc,"setblock 8 78 8 air","setblock 8 78 8 ic2:"+id);
    }
    boolean tick(Minecraft mc) throws Exception {
        if (delay-->0) return false;
        System.out.println("IC2_INTERACTION "+step);
        delay=9;
        var raw=mc.player.containerMenu;
        switch (step) {
            case 0 -> {
                commands(mc,"gamemode survival @a","clear @a","fill 4 78 5 13 82 10 air",
                        "kill @e[type=item]","kill @e[type=experience_orb]",
                        "setblock 8 78 8 ic2:steam_generator{pressure:110,flow:123,in:\"minecraft:water\",amount:6300,temperature:152.5f,scale:12300}");
                delay=24;
            }
            case 1,5,9,13,18 -> open(mc,8);
            case 2 -> {
                var menu=(GeneratorMenu)raw;
                require(menu.slots.size()==0 && menu.value(FLOW)==123 && menu.value(PRESSURE)==110
                        && menu.value(INPUT)==6300 && menu.value(SCALE)==12300,"boiler initial values");
                click(mc,27,29,0);
                click(mc,37,53,0);
                click(mc,47,29,0);
                click(mc,106,166,0);
                click(mc,116,190,0);
                click(mc,126,166,0);
            }
            case 3 -> {
                var menu=(GeneratorMenu)raw;
                require(menu.value(FLOW)==214 && menu.value(PRESSURE)==201,"boiler clicks "+menu.value(FLOW)+"/"+menu.value(PRESSURE));
                screenshot(mc,"boiler-hot");
            }
            case 4 -> replace(mc,"canner{ic2Mode:0,ic2InputFluid:\"minecraft:water\",ic2InputAmount:2700,ic2OutputFluid:\"ic2:coolant\",ic2OutputAmount:3300}");
            case 6 -> {
                var menu=(MachineMenu)raw;
                require(menu.value(5)==0 && menu.value(MachineMenu.INPUT_VOLUME)==2700 && menu.value(MachineMenu.OUTPUT_VOLUME)==3300,"canner initial tanks");
                click(mc,85,86,1);
            }
            case 7 -> {
                var menu=(MachineMenu)raw;
                require(menu.value(5)==3,"right-click mode "+menu.value(5));
                screenshot(mc,"canner-enrich");
                click(mc,85,86,0);
                click(mc,85,68,0);
            }
            case 8 -> {
                var menu=(MachineMenu)raw;
                require(menu.value(5)==0 && menu.value(MachineMenu.INPUT_VOLUME)==3300 && menu.value(MachineMenu.OUTPUT_VOLUME)==2700,"left click and swap");
                replace(mc,"scanner_machine{scan:3300,scanState:2,current:\"minecraft:diamond\"}");
                commands(mc,"item replace block 8 78 8 container.2 with ic2:crystal_memory");
            }
            case 10 -> {
                var menu=(MatterMenu)raw;
                require(menu.enabled(1) && !menu.getSlot(38).getItem().has(DataComponents.CUSTOM_DATA),"scanner must await save");
                screenshot(mc,"scanner-ready");
                click(mc,155,55,0);
            }
            case 11 -> {
                var menu=(MatterMenu)raw;
                var disk=menu.getSlot(38).getItem();
                String value=disk.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getStringOr("ic2Pattern","");
                require("minecraft:diamond".equals(value) && !menu.enabled(1),"scanner result "+value);
                var hints=disk.getTooltipLines(net.minecraft.world.item.Item.TooltipContext.of(mc.level),
                        mc.player,net.minecraft.world.item.TooltipFlag.NORMAL);
                require(hints.stream().anyMatch(c -> c.getString().endsWith("24.1 mB")),
                        "Missing scanned diamond price "+hints);
                System.out.println("IC2_DISK_PRICE 24.1 mB");
                mc.gameMode.handleInventoryButtonClick(menu.containerId,1);
                shift(mc,38);
            }
            case 12 -> {
                require(count(raw,0,36,"ic2:crystal_memory")==1 && !raw.getSlot(38).hasItem(),"single pattern disk");
                replace(mc,"industrial_workbench");
                commands(mc,"item replace block 8 78 8 container.18 with minecraft:oak_log",
                        "item replace block 8 78 8 container.27 with ic2:forge_hammer",
                        "item replace block 8 78 8 container.28 with minecraft:iron_ingot",
                        "item replace block 8 78 8 container.29 with ic2:cutter",
                        "item replace block 8 78 8 container.30 with ic2:copper_plate");
            }
            case 14 -> {
                var menu=(WorkbenchMenu)raw;
                require(count(menu,36,37,"minecraft:oak_planks")==4 && count(menu,66,67,"ic2:iron_plate")==1
                        && count(menu,69,70,"ic2:copper_cable")==2,"three results "+menu.getSlot(36).getItem()+" "+menu.getSlot(66).getItem()+" "+menu.getSlot(69).getItem());
                screenshot(mc,"workbench-loaded");
                shift(mc,36);
                shift(mc,66);
                shift(mc,69);
                shift(mc,69);
            }
            case 15 -> {
                require(count(raw,46,64,"minecraft:oak_planks")==4 && count(raw,46,64,"ic2:iron_plate")==1
                        && count(raw,46,64,"ic2:copper_cable")==2,"three outputs debited once");
                require(raw.getSlot(64).getItem().getDamageValue()==1 && raw.getSlot(67).getItem().getDamageValue()==1,"tool wear");
                commands(mc,"item replace block 8 78 8 container.22 with minecraft:redstone 3");
            }
            case 16 -> {
                require(count(raw,37,46,"minecraft:redstone")==3,"item for clear button");
                click(mc,100,49,0);
                delay=14;
            }
            case 17 -> {
                require(count(raw,37,46,"minecraft:redstone")==0 && count(raw,46,64,"minecraft:redstone")==3,"clear to storage");
                replace(mc,"electric_furnace{ic2Xp:2.5d}");
                commands(mc,"experience set @a 0 levels","experience set @a 0 points");
            }
            case 19 -> {
                var menu=(MachineMenu)raw;
                require(menu.value(MachineMenu.XP)==2,"stored XP");
                screenshot(mc,"furnace-xp");
                click(mc,15,60,0);
                click(mc,15,60,0);
                delay=60;
            }
            case 20 -> {
                require(((MachineMenu)raw).value(MachineMenu.XP)==0,"XP button sync");
                var server=mc.getSingleplayerServer();
                var id=mc.player.getUUID();
                server.execute(()->{
                    var player=server.getPlayerList().getPlayer(id);
                    if (player==null) return;
                    var world=player.level();
                    var furnace=world.getBlockEntity(new BlockPos(8,78,8));
                    if (furnace!=null) furnaceXp=furnace.saveCustomOnly(world.registryAccess()).getDoubleOr("ic2Xp",-1);
                    awarded=player.totalExperience;
                });
            }
            case 21 -> {
                require(awarded==2 && furnaceXp==.5,"XP after double click "+awarded+" and "+furnaceXp);
                replace(mc,"nuke{Items:[{Slot:0b,id:\"ic2:itnt\",count:17}]}");
                commands(mc,"clear @a","kill @e[type=item]");
            }
            case 22,27,32,36,40,45,49,55 -> open(mc,8);
            case 23 -> {
                var menu=(DeviceMenu)raw;
                require(menu.layout.name().equals(DeviceLayout.NUKE) && count(raw,0,9,"ic2:itnt")==17,"one physical outside slot");
                screenshot(mc,"nuke-shared-stack");
                for (int i=8; i>1; i--) shift(mc,i);
            }
            case 24 -> {
                require(count(raw,0,9,"ic2:itnt")==0 && count(raw,9,45,"ic2:itnt")==17,"withdraw only one copy");
                for (int i=9; i<45; i++) if (count(raw,i,i+1,"ic2:itnt")>0) shift(mc,i);
                // Pick up through one image, then drag across every other image of the same physical slot.
                input(mc,3,0,ContainerInput.PICKUP);
                input(mc,-999,0,ContainerInput.QUICK_CRAFT);
                for (int i=1; i<=8; i++) input(mc,i,1,ContainerInput.QUICK_CRAFT);
                input(mc,-999,2,ContainerInput.QUICK_CRAFT);
            }
            case 25 -> {
                require(raw.getCarried().isEmpty() && count(raw,1,2,"ic2:itnt")==17
                        && count(raw,2,45,"ic2:itnt")==0,"dragging never duplicates the shared stack");
                input(mc,6,1,ContainerInput.PICKUP);
                input(mc,0,0,ContainerInput.PICKUP_ALL);
                require(raw.getCarried().getCount()==17 && count(raw,0,9,"ic2:itnt")==0,"pickup-all sees the shared stack once");
                input(mc,8,0,ContainerInput.PICKUP);
            }
            case 26 -> {
                require(raw.getCarried().isEmpty() && count(raw,0,45,"ic2:itnt")==17,"pickup-all keeps the quantity");
                replace(mc,"trade_o_mat{ic2Owner:\""+mc.player.getUUID()+"\"}");
                commands(mc,"clear @a","kill @e[type=item]","setblock 7 78 8 barrel",
                        "item replace block 7 78 8 container.0 with minecraft:diamond",
                        "item replace block 8 78 8 container.0 with minecraft:emerald 2",
                        "item replace block 8 78 8 container.1 with minecraft:diamond",
                        "item replace entity @a inventory.0 with minecraft:emerald 4");
            }
            case 28 -> {
                var menu=(DeviceMenu)raw;
                require(menu.value(DeviceLayout.Field.STOCK)==1 && count(raw,0,1,"minecraft:emerald")==4,"trade stock");
                shift(mc,0);
            }
            case 29 -> {
                var menu=(DeviceMenu)raw;
                require(menu.value(DeviceLayout.Field.STOCK)==0 && menu.value(DeviceLayout.Field.SALES)==1
                        && count(raw,36,37,"minecraft:emerald")==2 && count(raw,37,38,"minecraft:diamond")==1
                        && count(raw,38,39,"minecraft:emerald")==2 && count(raw,39,40,"minecraft:diamond")==1,
                        "one payment, no template change");
                screenshot(mc,"trade-purchased");
                shift(mc,39);
                shift(mc,39);
                if (menu.layout.name().equals(DeviceLayout.TRADE_ADMIN)) click(mc,162,14,0);
            }
            case 30 -> {
                var menu=(DeviceMenu)raw;
                require(count(raw,0,36,"minecraft:diamond")==1,"one withdrawal on duplicate shift-click");
                if (menu.layout.name().equals(DeviceLayout.TRADE_ADMIN)) {
                    require(menu.value(DeviceLayout.Field.STOCK)==-1 && menu.value(DeviceLayout.Field.SALES)==2
                            && !raw.getSlot(38).hasItem() && count(raw,39,40,"minecraft:diamond")==1,
                            "infinite stock still consumes the second payment");
                    click(mc,162,14,0);
                }
            }
            case 31 -> {
                require(((DeviceMenu)raw).value(DeviceLayout.Field.STOCK)==0,"infinite stock disabled");
                replace(mc,"energy_o_mat{ic2Owner:\""+mc.player.getUUID()+"\",ic2Offer:1000}");
                commands(mc,"setblock 7 78 8 air","clear @a","kill @e[type=item]");
            }
            case 33 -> {
                require(((DeviceMenu)raw).value(DeviceLayout.Field.OFFER)==1000,"initial EU offer");
                click(mc,150,51,0);
            }
            case 34 -> {
                require(((DeviceMenu)raw).value(DeviceLayout.Field.OFFER)==1100,"raise EU offer");
                screenshot(mc,"energy-offer");
                click(mc,118,21,0);
            }
            case 35 -> {
                require(((DeviceMenu)raw).value(DeviceLayout.Field.OFFER)==100,"clamp EU offer");
                replace(mc,"chunk_loader{ic2Energy:2500}");
            }
            case 37 -> {
                require(((DeviceMenu)raw).value(DeviceLayout.Field.MAP1)==256,"only center selected");
                click(mc,113,88,0,false);
            }
            case 38 -> {
                require(((DeviceMenu)raw).value(DeviceLayout.Field.MAP1)==768,"east chunk enabled");
                screenshot(mc,"chunk-east");
                click(mc,97,88,0,false);
                click(mc,113,88,0,false);
            }
            case 39 -> {
                require(((DeviceMenu)raw).value(DeviceLayout.Field.MAP1)==256,"east chunk removed, center remains");
                replace(mc,"uu_assembly_bench");
                commands(mc,"clear @a","item replace entity @a inventory.0 with ic2:matter 4");
            }
            case 41 -> {
                var menu=(MatterMenu)raw;
                require(menu.value(MatterLayout.Field.MASK)==0 && count(raw,0,1,"ic2:matter")==4,"empty UU stencil");
                input(mc,0,0,ContainerInput.PICKUP);
                input(mc,37,0,ContainerInput.PICKUP);
                input(mc,38,0,ContainerInput.PICKUP);
                input(mc,0,0,ContainerInput.PICKUP);
                shift(mc,37);
            }
            case 42 -> {
                require(((MatterMenu)raw).value(MatterLayout.Field.MASK)==3 && count(raw,0,1,"ic2:matter")==4
                        && count(raw,36,69,"ic2:matter")==0,"stencil creates no physical items");
                shift(mc,0);
            }
            case 43 -> {
                require(count(raw,47,48,"ic2:matter")==2 && count(raw,49,50,"ic2:matter")==2
                        && count(raw,0,36,"ic2:matter")==0,"balance UU across selected slots");
                screenshot(mc,"uu-stencil");
                input(mc,37,0,ContainerInput.PICKUP);
                input(mc,38,0,ContainerInput.PICKUP);
                shift(mc,47);
                shift(mc,49);
            }
            case 44 -> {
                require(((MatterMenu)raw).value(MatterLayout.Field.MASK)==0 && count(raw,0,36,"ic2:matter")==4
                        && count(raw,36,69,"ic2:matter")==0 && raw.getCarried().isEmpty(),"UU withdrawal after clearing stencil");
                replace(mc,"reactor_fluid_port");
                commands(mc,"clear @a","item replace entity @a inventory.0 with ic2:ejector_upgrade",
                        "item replace entity @a inventory.1 with ic2:fluid_ejector_upgrade 2",
                        "item replace entity @a inventory.2 with ic2:fluid_pulling_upgrade");
            }
            case 46 -> {
                require(raw instanceof DeviceMenu menu && menu.layout.name().equals(DeviceLayout.REACTOR_PORT)
                        && raw.slots.size()==37 && raw.getSlot(0).x==80 && raw.getSlot(0).y==43,
                        "reactor port window");
                shift(mc,1);
            }
            case 47 -> {
                require(!raw.getSlot(0).hasItem() && count(raw,1,37,"ic2:ejector_upgrade")==1,
                        "reject item-only upgrade");
                shift(mc,2);
            }
            case 48 -> {
                require(count(raw,0,1,"ic2:fluid_ejector_upgrade")==2
                        && count(raw,1,37,"ic2:fluid_ejector_upgrade")==0,"install two port upgrades");
                screenshot(mc,"port-installed");
                mc.player.closeContainer();
            }
            case 50 -> {
                require(count(raw,0,1,"ic2:fluid_ejector_upgrade")==2,"upgrades persisted on reopen");
                click(mc,88,51,1,false);
            }
            case 51 -> {
                require(count(raw,0,1,"ic2:fluid_ejector_upgrade")==1 && raw.getCarried().getCount()==1
                        && raw.getCarried().getItem()==raw.getSlot(0).getItem().getItem(),"split port stack");
                click(mc,88,51,0,false);
            }
            case 52 -> {
                require(count(raw,0,1,"ic2:fluid_ejector_upgrade")==2 && raw.getCarried().isEmpty(),"rejoin port stack");
                shift(mc,0);
                shift(mc,3);
            }
            case 53 -> {
                require(count(raw,0,1,"ic2:fluid_pulling_upgrade")==1
                        && count(raw,1,37,"ic2:fluid_ejector_upgrade")==2,"swap port upgrades");
                screenshot(mc,"port-pulling");
                shift(mc,0);
                shift(mc,0);
            }
            case 54 -> {
                require(!raw.getSlot(0).hasItem() && raw.getCarried().isEmpty(),"second extraction empty");
                mc.player.closeContainer();
            }
            case 56 -> {
                require(!raw.getSlot(0).hasItem() && raw.getCarried().isEmpty()
                        && count(raw,1,37,"ic2:ejector_upgrade")==1
                        && count(raw,1,37,"ic2:fluid_ejector_upgrade")==2
                        && count(raw,1,37,"ic2:fluid_pulling_upgrade")==1,"port inventory after second reopen");
                System.out.println("IC2_PORT_UI_PASS rejected item module, split, rejoin, two reopens, no duplicate");
                mc.player.closeContainer();
                commands(mc,"gamemode creative @a","clear @a");
                System.out.println("IC2_INTERACTION_PASS boiler, canner, scanner, workbench, XP, nuke, trade, energy, loader, UU, reactor port");
                return true;
            }
        }
        step++;
        return false;
    }
}
