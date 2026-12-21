package ic2probe;

import ic2.port.MachineMenu;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.FurnaceMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static ic2probe.UXProbe.commands;
import static ic2probe.UXProbe.screenshot;
import static net.minecraft.world.InteractionHand.MAIN_HAND;

/** Play the first IC2 line with normal inventory packets. No intermediate products are supplied. */
final class SurvivalSurvey {
    private static final BlockPos BENCH=new BlockPos(6,78,9);
    private static final BlockPos RUBBER=new BlockPos(7,78,11), TIN=new BlockPos(6,78,11);
    private static final BlockPos GEN=new BlockPos(10,78,7), BAT=new BlockPos(10,78,8), MILL=new BlockPos(10,78,9);
    private final Minecraft mc;
    private final ArrayDeque<Action> actions = new ArrayDeque<>();
    private record Action(String name,BooleanSupplier ready,Runnable run,int delay) {}
    private final StringBuilder report=new StringBuilder("action\tresin\trubber\ttin\tplates\ttinCables\tcopperCables\tbatteries\tcasings\tcrushed\n");
    private int delay,waiting,number;
    private void add(String name,BooleanSupplier condition,Runnable run,int pause) {
        actions.add(new Action(name,condition,run,pause));
    }
    private void add(String name,Runnable run,int pause) { add(name,()->true,run,pause); }
    private AbstractContainerMenu menu() { return mc.player.containerMenu; }
    private boolean world() { return menu()==mc.player.inventoryMenu && mc.gui.screen()==null; }
    private static String id(ItemStack stack) {
        return stack.isEmpty()?"air":BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
    }
    private String slot(int index) { return id(menu().getSlot(index).getItem()); }
    private int amount(int index) { return menu().getSlot(index).getItem().getCount(); }
    private boolean block(BlockPos pos,String name) {
        return BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(pos).getBlock()).getPath().equals(name);
    }
    private int count(String name) {
        int n=0;
        for (var stack:mc.player.getInventory().getNonEquipmentItems()) if (id(stack).equals(name)) n+=stack.getCount();
        return n;
    }
    private int find(String name) {
        for (int i=0;i<menu().slots.size();i++) {
            var s=menu().getSlot(i);
            if (s.container==mc.player.getInventory() && id(s.getItem()).equals(name)) return i;
        }
        throw new IllegalStateException("Missing "+name+" at "+number);
    }
    private void check(boolean ok,String reason) {
        if (!ok) throw new IllegalStateException("Survival step "+number+" "+reason);
    }
    private void click(int index,int button,ContainerInput input) {
        mc.gameMode.handleContainerInput(menu().containerId,index,button,input,mc.player);
    }
    private void shift(int index) { click(index,0,ContainerInput.QUICK_MOVE); }
    private void put(int index,String item,int n) {
        int source=find(item);
        check(menu().getCarried().isEmpty() && !menu().getSlot(index).hasItem() && amount(source)>=n,
                item+" x"+n+" into "+index+" from "+source+" available "+amount(source));
        boolean all = amount(source)==n;
        click(source,0,ContainerInput.PICKUP);
        if (all) click(index,0,ContainerInput.PICKUP);
        else {
            for (int i=0;i<n;i++) click(index,1,ContainerInput.PICKUP);
            click(source,0,ContainerInput.PICKUP);
        }
        check(menu().getCarried().isEmpty() && slot(index).equals(item) && amount(index)==n,"failed transfer "+item);
    }
    private void use(BlockPos pos,Direction face) {
        var point=Vec3.atCenterOf(pos).add(face.getStepX()*.5,face.getStepY()*.5,face.getStepZ()*.5);
        mc.gameMode.useItemOn(mc.player,MAIN_HAND,new BlockHitResult(point,face,pos,false));
    }
    private void select(String item) {
        add("equip "+item,()->world() && count(item)>0,()->{
            if (!id(mc.player.getMainHandItem()).equals(item)) {
                click(find(item),mc.player.getInventory().getSelectedSlot(),ContainerInput.SWAP);
            }
        },4);
    }
    private void place(String item,BlockPos pos) {
        select(item);
        add("place "+item,()->id(mc.player.getMainHandItem()).equals(item),()->use(pos.below(),Direction.UP),5);
        add("placed "+item,()->block(pos,item),()->{},1);
    }
    private void open(BlockPos pos) { add("open "+pos.toShortString(),this::world,()->use(pos,Direction.SOUTH),6); }
    private void close() { add("close menu",()->mc.player.closeContainer(),5); }
    private void craft(String result,int count,int runs,String pattern,String... types) {
        add("grid "+result,()->menu() instanceof CraftingMenu,()->{
            for (int i=0;i<pattern.length();i++) {
                int index=pattern.charAt(i)-'1';
                if (index<0) continue;
                String name=types[index];
                int used = name.equals("cutter") || name.equals("forge_hammer") ? 1 : runs;
                put(i+1,name,used);
            }
        },5);
        add("craft "+result,()->menu() instanceof CraftingMenu && slot(0).equals(result) && amount(0)==count,()->{
            if (List.of("circuit","batbox","macerator").contains(result)) screenshot(mc,"survival-"+result);
            shift(0);
        },6);
        add("result "+result,()->count(result)==runs*count,()->{
            for (int i=1;i<=9;i++) if (menu().getSlot(i).hasItem()) {
                check(slot(i).equals("forge_hammer") || slot(i).equals("cutter"),"leftover "+slot(i));
                shift(i);
            }
        },3);
    }
    private void fire(BlockPos pos,String ingredient,int n) {
        open(pos);
        add("smelt "+ingredient,()->menu() instanceof FurnaceMenu,()->{
            put(0,ingredient,n);
            put(1,"coal",2);
        },6);
        close();
    }
    private void take(BlockPos pos,String item,int n) {
        open(pos);
        add("collect "+item,()->menu() instanceof FurnaceMenu && slot(2).equals(item) && amount(2)==n,()->{
            if (item.equals("rubber")) screenshot(mc,"survival-rubber");
            shift(2);
        },5);
        close();
    }
    private void wear(String name,int expected) {
        var stack=menu().getSlot(find(name)).getItem();
        check(stack.getDamageValue()==expected,name+" damage "+stack.getDamageValue()+" expected "+expected);
    }
    private boolean machine(String machine) { return menu() instanceof MachineMenu m && m.name.equals(machine); }

    SurvivalSurvey(Minecraft mc) {
        this.mc=mc;
        add("materials",()->commands(mc,"time set day","weather clear","gamemode survival @a","clear @a",
                "effect clear @a","kill @e[type=item]","fill 2 78 2 14 94 14 air","fill 2 77 2 14 77 14 stone",
                "setblock 6 78 9 crafting_table","fill 7 78 8 9 81 8 ic2:rubber_wood[facing=south,resin=2]",
                "tp @a 8.5 78 9.65 180 0","give @a oak_planks 10","give @a stick 2","give @a iron_ingot 27",
                "give @a copper_ingot 3","give @a ic2:tin_ore 10","give @a cobblestone 26",
                "give @a redstone 10","give @a flint 3","give @a coal 5","give @a raw_copper"),22);
        open(BENCH);
        craft("treetap",1,1," 1 1111  ","oak_planks");
        craft("furnace",1,3,"1111 1111","cobblestone");
        craft("forge_hammer",1,1,"11 12211 ","iron_ingot","stick");
        close();
        select("treetap");
        for (int y=78;y<=81;y++) for (int x=7;x<=9;x++) {
            var pos=new BlockPos(x,y,8);
            add("tap "+x+" "+y,()->use(pos,Direction.SOUTH),4);
        }
        add("harvest",()->count("resin")>=11,()->{
            wear("treetap",12);
            screenshot(mc,"survival-tapping");
        },4);
        place("furnace",RUBBER);
        place("furnace",TIN);
        fire(RUBBER,"resin",11);
        fire(TIN,"tin_ore",10);
        add("advance smelting",()->commands(mc,"tick sprint 2210"),30);
        take(RUBBER,"rubber",11);
        take(TIN,"tin_ingot",10);
        open(BENCH);
        craft("iron_plate",1,20,"12","iron_ingot","forge_hammer");
        craft("tin_plate",1,10,"12","tin_ingot","forge_hammer");
        craft("copper_plate",1,3,"12","copper_ingot","forge_hammer");
        craft("cutter",1,1,"1 1 1 2 2","iron_plate","iron_ingot");
        // Leave two tin plates for the cable. The casing grid uses eight plates.
        craft("tin_casing",2,8,"12","tin_plate","forge_hammer");
        craft("tin_cable",3,2,"12","tin_plate","cutter");
        craft("copper_cable",2,3,"12","copper_plate","cutter");
        craft("insulated_copper_cable",1,6,"12","copper_cable","rubber");
        craft("insulated_tin_cable",1,5,"12","tin_cable","rubber");
        craft("re_battery",1,4," 1 232232","insulated_tin_cable","tin_casing","redstone");
        craft("batbox",1,1,"121333111","oak_planks","insulated_tin_cable","re_battery");
        craft("machine",1,2,"1111 1111","iron_plate");
        craft("generator",1,1,"1  2  3  ","re_battery","machine","furnace");
        craft("circuit",1,1,"111232111","insulated_copper_cable","redstone","iron_plate");
        craft("macerator",1,1,"111232 4 ","flint","cobblestone","machine","circuit");
        add("materials balance",()->{
            wear("forge_hammer",41);
            wear("cutter",5);
            for(String key:List.of("oak_planks","stick","iron_ingot","copper_ingot","tin_ingot","tin_ore","cobblestone",
                    "redstone","flint","rubber","iron_plate","tin_plate","copper_plate","copper_cable","tin_casing",
                    "machine","re_battery","insulated_tin_cable","insulated_copper_cable"))
                check(count(key)==0,"unexpected "+key+" count="+count(key));
            check(count("coal")==1 && count("tin_cable")==1,"remaining coal and bare tin");
        },3);
        close();
        add("walk to line",()->commands(mc,"tp @a 10.5 78 11.4 180 8"),10);
        place("generator",GEN);
        place("batbox",BAT);
        place("macerator",MILL);
        open(MILL);
        add("insert ore",()->machine("macerator"),()->shift(find("raw_copper")),6);
        close();
        open(GEN);
        add("start generator",()->machine("generator"),()->shift(find("coal")),7);
        close();
        open(MILL);
        add("observe mill",()->machine("macerator"),()->screenshot(mc,"survival-working"),6);
        add("collect copper",()->{
            if (!machine("macerator")) return false;
            for (int i=0;i<menu().slots.size();i++)
                if (menu().getSlot(i).container!=mc.player.getInventory() && slot(i).equals("crushed_copper") && amount(i)==2)
                    return true;
            return false;
        },()->{
            screenshot(mc,"survival-crushed");
            for (int i=0;i<menu().slots.size();i++)
                if (menu().getSlot(i).container!=mc.player.getInventory() && slot(i).equals("crushed_copper")) {
                    shift(i);
                    break;
                }
        },6);
        add("product balance",()->count("crushed_copper")==2,()->{
            check(count("raw_copper")==0 && count("coal")==0,"input was not spent");
            check(menu().getCarried().isEmpty(),"carried remainder");
        },3);
        close();
    }

    boolean tick() throws Exception {
        if (delay-->0) return false;
        var action=actions.peek();
        if (action==null) {
            Files.writeString(Path.of("survival.tsv"),report);
            System.out.println("IC2_SURVIVAL_PASS 18 recipes, 12 taps, 2 furnaces, hammer 41, cutter 5, generator, BatBox, two crushed copper");
            return true;
        }
        if (!action.ready().getAsBoolean()) {
            if (++waiting>400) throw new IllegalStateException("Timeout waiting for "+action.name()+" "+menu().getClass().getSimpleName()
                    +" slot0="+slot(0)+" cursor="+menu().getCarried()+" player="+mc.player.getInventory().getNonEquipmentItems());
            return false;
        }
        System.out.println("IC2_SURVIVAL "+(++number)+" "+action.name());
        action.run().run();
        report.append(action.name());
        for(String name:List.of("resin","rubber","tin_ingot","iron_plate","tin_cable","copper_cable","re_battery","machine","crushed_copper"))
            report.append('\t').append(count(name));
        report.append('\n');
        actions.remove();
        delay=action.delay();
        waiting=0;
        return false;
    }
}
