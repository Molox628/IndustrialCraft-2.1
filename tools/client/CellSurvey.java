package ic2probe;

import ic2.port.fluids.NativeCells;
import ic2.port.transport.TransportMenu;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.AABB;

import static ic2probe.UXProbe.commands;
import static ic2probe.UXProbe.open;
import static ic2probe.UXProbe.screenshot;

/** Survival exchange via real packets, client data components, Shift, menu transfers and hover. */
final class CellSurvey {
    private static final BlockPos SITE=new BlockPos(8,78,8);
    private static final String GIVE="item replace entity @a weapon.mainhand with ic2:fluid_cell[custom_data={serial:19}]";
    private final List<String> rows=new ArrayList<>(List.of("step\thand\tmB\ttank\tmenu"));
    private int step,delay,retries;
    private static String contents(int amount) {
        return "data merge block 8 78 8 {ic2FluidId:\"ic2:coolant\",ic2Amount:"+amount+"}";
    }
    private static String name(ItemStack stack) { return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(); }
    private static int amount(ItemStack stack) {
        var state=NativeCells.resolve().read(stack);
        return state==null ? -1 : state.amount();
    }
    private static void check(boolean value,String message) { if (!value) throw new AssertionError(message); }

    private static void verify(Minecraft mc, ItemStack stack, String item, int expected, boolean water) {
        check(name(stack).equals("ic2:"+item) && stack.getCount()==1 && amount(stack)==expected,
                item+" "+expected+" got "+stack+" "+amount(stack));
        var data=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        check(data.getIntOr("serial",0)==19 && (item.equals("partial_water_cell") || !data.contains("ic2CropMb")),
                "Shell data "+data);
        if(expected==0) return;
        String model="ic2:"+(water && expected<1000?"partial_water":water?"water":"coolant")+"_cell";
        check(model.equals(String.valueOf(stack.get(DataComponents.ITEM_MODEL))),"Cell model "+stack.get(DataComponents.ITEM_MODEL));
        String line=Component.translatable("ic2.cell.contents",
                Component.translatable(water?"block.minecraft.water":"fluid.ic2.coolant"),expected).getString();
        var tooltip=Screen.getTooltipFromItem(mc,stack);
        check(tooltip.stream().filter(t->line.equals(t.getString())).count()==1,"Expected "+line+" in "+tooltip);
        System.out.println("IC2_CELL_TOOLTIP "+line);
    }

    private static int tank(TransportMenu menu) throws Exception {
        var method=TransportMenu.class.getDeclaredMethod("amount");
        method.setAccessible(true);
        return (int)method.invoke(menu);
    }
    private static void shift(Minecraft mc,int index) {
        mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId,index,0,ContainerInput.QUICK_MOVE,mc.player);
    }
    private static int owned(Minecraft mc,String item) {
        var menu=mc.player.containerMenu;
        for(int i=0;i<menu.slots.size();i++) {
            var slot=menu.getSlot(i);
            if(slot.container==mc.player.getInventory() && name(slot.getItem()).equals("ic2:"+item)) return i;
        }
        return -1;
    }
    private static void hover(Minecraft mc,int slot) throws Exception {
        var screen=(AbstractContainerScreen<?>)mc.gui.screen();
        var s=mc.player.containerMenu.getSlot(slot);
        var window=mc.getWindow();
        double x=(GuiSurvey.size(screen,"leftPos")+s.x+8.)*window.getScreenWidth()/window.getGuiScaledWidth();
        double y=(GuiSurvey.size(screen,"topPos")+s.y+8.)*window.getScreenHeight()/window.getGuiScaledHeight();
        mc.mouseHandler.onMove(window.handle(),x,y,0,0);
    }

    boolean tick(Minecraft mc) throws Exception {
        if(delay>0) { delay--; return false; }
        var player=mc.player;
        var hand=player.getMainHandItem();
        var menu=player.containerMenu instanceof TransportMenu m ? m : null;
        int stored=menu==null?-1:tank(menu);
        String row=step+"\t"+name(hand)+"\t"+amount(hand)+"\t"+stored+"\t"+(menu!=null);
        if (++retries>80) throw new AssertionError("Cell timeout "+row+" "+mc.gui.screen());
        switch(step) {
            case 0 -> commands(mc,"time set noon","weather clear","clear @a","gamemode survival @a",
                    "fill 1 78 1 15 85 15 air","fill 1 77 1 15 77 15 smooth_stone",
                    "tp @a 8.5 78 11 180 24","setblock 8 78 8 ic2:iron_tank",contents(377),GIVE);
            case 1 -> {
                if (player.isCreative() || amount(hand)!=0 || !mc.level.getBlockState(SITE).hasBlockEntity()) return false;
                open(mc,8);
            }
            case 2 -> {
                if (amount(hand)!=377) return false;
                verify(mc,hand,"universal_cell",377,false);
                screenshot(mc,"cells-partial");
                commands(mc,contents(623));
            }
            case 3 -> open(mc,8);
            case 4 -> {
                if(amount(hand)!=1000) return false;
                verify(mc,hand,"coolant_cell",1000,false);
                commands(mc,contents(31001));
            }
            case 5 -> open(mc,8);
            case 6 -> {
                if(amount(hand)!=1) return false;
                verify(mc,hand,"universal_cell",1,false);
                commands(mc,contents(31999));
                mc.options.keyShift.setDown(true);
            }
            case 7 -> {
                check(player.isShiftKeyDown(),"Missing Shift input");
                open(mc,8);
            }
            case 8 -> {
                mc.options.keyShift.setDown(false);
                if(amount(hand)!=0) return false;
                verify(mc,hand,"fluid_cell",0,false);
                player.getInventory().setSelectedSlot((player.getInventory().getSelectedSlot()+1)%9);
            }
            case 9 -> open(mc,8);
            case 10 -> {
                if(menu==null || stored!=32000 || mc.gui.screen()==null) return false;
                screenshot(mc,"cells-tank");
                // The original main panel has only player slots. A hopper can expose the
                // auxiliary cell page by leaving one partly filled shell in slot 2.
                commands(mc,contents(377),"clear @a","setblock 8 79 8 hopper[facing=down]",
                        "item replace block 8 79 8 container.0 with ic2:fluid_cell[custom_data={serial:19}]");
            }
            case 11 -> {
                if(menu==null || stored!=0 || owned(mc,"fluid_cell")>=0) return false;
                check(menu.slots.size()==36,"Main panel slots");
                InteractionProbe.click(mc,19,41,0);
            }
            case 12 -> {
                if(menu==null || menu.slots.size()!=40 || stored!=0 || amount(menu.getSlot(2).getItem())!=377) return false;
                verify(mc,menu.getSlot(2).getItem(),"universal_cell",377,false);
                hover(mc,2);
            }
            case 13 -> {
                screenshot(mc,"cells-hover");
                commands(mc,contents(623));
            }
            case 14 -> {
                if(menu==null || stored!=0 || !menu.getSlot(3).hasItem()) return false;
                verify(mc,menu.getSlot(3).getItem(),"coolant_cell",1000,false);
                check(!menu.getSlot(2).hasItem(),"Unconsumed partial cell");
                screenshot(mc,"cells-filled");
                shift(mc,3);
            }
            case 15 -> {
                int index=owned(mc,"coolant_cell");
                if(menu==null || index<0 || menu.getSlot(3).hasItem()) return false;
                shift(mc,index);
            }
            case 16 -> {
                if(menu==null || stored!=1000 || !menu.getSlot(1).hasItem()) return false;
                verify(mc,menu.getSlot(1).getItem(),"fluid_cell",0,false);
                check(!menu.getSlot(0).hasItem() && !menu.getSlot(2).hasItem() && !menu.getSlot(3).hasItem(),
                        "Extra machine stack");
                shift(mc,1);
            }
            case 17 -> {
                if(menu==null || owned(mc,"fluid_cell")<0 || menu.getSlot(1).hasItem()) return false;
                int count=0;
                for(var stack:player.getInventory().getNonEquipmentItems()) count+=stack.getCount();
                check(count==1 && menu.getCarried().isEmpty(),"Extra capsule "+count);
                int returned=menu.getSlot(owned(mc,"fluid_cell")).getContainerSlot();
                check(returned>=0 && returned<9,"Expected Quick Move to a free hotbar slot "+returned);
                player.closeContainer();
                player.getInventory().setSelectedSlot(returned);
                commands(mc,"data merge block 8 78 8 {ic2FluidId:\"minecraft:water\",ic2Amount:1}");
            }
            case 18 -> {
                if(menu!=null || amount(hand)!=0) return false;
                open(mc,8);
            }
            case 19 -> {
                if(amount(hand)!=1) return false;
                verify(mc,hand,"partial_water_cell",1,true);
                commands(mc,"data merge block 8 78 8 {ic2FluidId:\"minecraft:water\",ic2Amount:999}");
            }
            case 20 -> open(mc,8);
            case 21 -> {
                if(amount(hand)!=1000) return false;
                verify(mc,hand,"water_cell",1000,true);
                check(mc.level.getEntitiesOfClass(ItemEntity.class,new AABB(SITE).inflate(5)).isEmpty(),"Cell spill");
            }
            default -> throw new AssertionError(step);
        }
        rows.add(row);
        System.out.println("IC2_CELL_STEP "+row);
        retries=0;
        delay=step==0?23:9;
        if(++step<22) return false;
        java.nio.file.Files.write(mc.gameDirectory.toPath().resolve("cells.tsv"),rows);
        return true;
    }
}
