package ic2test.start;

import com.mojang.authlib.GameProfile;
import ic2.port.energy.EnergizedItem;
import dev.architectury.event.events.common.TickEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.nbt.*;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.*;

/**
 * Test-only server player for seed 42. No operator or network connection.
 * Travel and resource gathering are accelerated. All IC2 machine ticks come from the server.
 */
final class Starter extends ServerPlayer {
    private static boolean done;
    private static Starter player;
    private static int wait;
    private static final Path SAVE=Path.of("fresh-player.dat");
    private static final Path TRACE=Path.of("fresh-line.tsv");
    private static final int BEFORE_STOP=110, AFTER_RESUME=335, IDLE=25, WARMUP=10, TRANSFER=30;
    private static final Path LEDGER=Path.of("fresh-ticks.tsv");
    private final StringBuilder samples=new StringBuilder();
    private int phase, ticks;
    private final ServerLevel world;
    private Starter(ServerLevel world) {
        super(world.getServer(),world,new GameProfile(UUID.fromString("00000000-0000-4000-b001-000000000012"),"IC2Start"),ClientInformation.createDefault());
        this.world=world;
        // A local sink for the vanilla menu's slot updates. This player never connects to a socket.
        connection=new ServerGamePacketListenerImpl(world.getServer(),new net.minecraft.network.Connection(PacketFlow.SERVERBOUND),this,
                CommonListenerCookie.createInitial(getGameProfile(),false));
    }

    static void register() {
        if (!Files.isRegularFile(Path.of("fresh.scratch"))) return;
        TickEvent.SERVER_POST.register(server->{
            if (done) return;
            try {
                var world=server.overworld();
                if (wait++==0) tickets(world,true);
                if (player==null) {
                    if (wait<450 && !ready(world)) return;
                    check(ready(world),"Chunks still loading");
                    player=new Starter(world);
                    if (Files.exists(SAVE)) player.resume();
                    else player.play();
                    return;
                }
                if (!player.advance()) return;
                player.writeSamples();
                System.out.println("IC2_FRESH_PASS "+player.phase);
            } catch (Throwable e) { e.printStackTrace(); }
            done=true;
            tickets(server.overworld(),false);
            System.out.println("IC2_FRESH_END");
        });
    }
    private CompoundTag snapshot() {
        var data=TagValueOutput.createWithContext(ProblemReporter.DISCARDING,world.registryAccess());
        saveWithoutId(data);
        return data.buildResult();
    }
    private void checkpoint(int progress) throws java.io.IOException {
        check(containerMenu==inventoryMenu && inventoryMenu.getCarried().isEmpty(),"Busy at checkpoint");
        var saved=snapshot();
        check(saved.get("Inventory")!=null,"Missing player inventory");
        saved.putInt("TestPhase",phase+1);
        saved.putLong("TestSite",base.asLong());
        saved.putInt("TestProgress",progress);
        NbtIo.writeCompressed(saved,SAVE);
    }
    private void resume() throws java.io.IOException {
        var saved=NbtIo.readCompressed(SAVE,NbtAccounter.unlimitedHeap());
        phase=saved.getIntOr("TestPhase",-1);
        check(phase>=1 && phase<=3,"Invalid phase "+phase);
        base=BlockPos.of(saved.getLongOr("TestSite",0));
        load(TagValueInput.create(ProblemReporter.DISCARDING,world.registryAccess(),saved));
        check(saved.get("Inventory").equals(snapshot().get("Inventory")),"Inventory changed on restart");
        check(gameMode.getGameModeForPlayer()==GameType.SURVIVAL,"Survival mode lost");
        if (phase==3) {
            inspect("restart_charged",false);
            return;
        }
        int progress=inspect(phase==1 ? "restart_loaded" : "restart_empty",phase==1);
        check(progress>=saved.getIntOr("TestProgress",Integer.MAX_VALUE),"Progress lost on restart");
    }
    private boolean advance() throws java.io.IOException {
        int limit=switch (phase) {
            case 0 -> BEFORE_STOP;
            case 1 -> AFTER_RESUME;
            case 2 -> IDLE+TRANSFER;
            case 3 -> WARMUP+TRANSFER;
            default -> throw new AssertionError();
        };
        ticks++;
        sampleTick();
        if (ticks==IDLE && phase==2) {
            inspect("idle",false);
            insert(base.east(3),"re_battery",0);
        }
        // Entity readiness can precede block-entity ticking on the first loaded frame.
        // Insert into an already ticking BatBox to measure 22 consecutive transfers.
        if (phase==3 && ticks==WARMUP) insert(base.east(3),"re_battery",1);
        if (ticks<limit) return false;
        if (phase==0) checkpoint(inspect("pause",true));
        if (phase==1) {
            collect();
            checkpoint(inspect("collected",false));
        }
        if (phase==2) {
            takeBattery(0,2200);
            checkpoint(inspect("charged",false));
        }
        if (phase==3) {
            takeBattery(1,0);
            inspect("discharged",false);
        }
        return true;
    }
    private void writeSamples() {
        try {
            if (!Files.exists(LEDGER)) Files.writeString(LEDGER,
                    "phase\tstep\ttick\tgenerator_eu\tbatbox_eu\tmill_eu\tbattery_eu\tfuel_ticks\tprogress\traw\tcrushed\tspent_eu\tbudget_eu\n");
            Files.writeString(LEDGER,samples,java.nio.file.StandardOpenOption.APPEND);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
    // Read-only observation. No injected EU, calls to machine ticks or inventory mutations.
    private void sampleTick() {
        int charge=0, batteries=0, coal=0, raw=0, crushed=count("crushed_copper");
        for (var item:getInventory().getNonEquipmentItems()) if (id(item).equals("re_battery")) {
            batteries+=item.getCount();
            charge+=EnergizedItem.charge(item);
        }
        int[] eu=new int[3];
        int fuel=0, progress=0;
        for (int i=0;i<3;i++) {
            var tile=Objects.requireNonNull(world.getBlockEntity(machinePos(i)));
            var saved=tile.saveWithoutMetadata(world.registryAccess());
            eu[i]=saved.getIntOr("ic2Energy",-1);
            if (i==0) fuel=saved.getIntOr("ic2Fuel",-1);
            if (i==2) progress=saved.getIntOr("ic2Progress",-1);
            var inventory=(net.minecraft.world.Container)tile;
            for (int j=0;j<inventory.getContainerSize();j++) {
                var item=inventory.getItem(j);
                if (item.isEmpty()) continue;
                switch (id(item)) {
                    case "re_battery" -> {
                        check(i==1,"Battery outside BatBox");
                        batteries+=item.getCount();
                        charge+=EnergizedItem.charge(item);
                    }
                    case "raw_copper" -> raw+=item.getCount();
                    case "crushed_copper" -> crushed+=item.getCount();
                    case "coal" -> coal+=item.getCount();
                    default -> throw new AssertionError("Unexpected "+item);
                }
            }
        }
        int spent=crushed==2 ? 600 : progress*2;
        int budget=eu[0]+eu[1]+eu[2]+charge+spent+fuel*10+coal*4000;
        String sample=String.join("\t",""+phase,""+ticks,""+world.getGameTime(),""+eu[0],""+eu[1],""+eu[2],
                ""+charge,""+fuel,""+progress,""+raw,""+crushed,""+spent,""+budget);
        samples.append(sample).append('\n');
        check(progress>=0 && progress<300 && fuel>=0 && budget==4000,"Energy drift "+sample);
        check(batteries==1 && ((raw==1 && crushed==0) || (raw==0 && crushed==2 && progress==0)),
                "Progression changed "+sample);
    }
    private BlockPos machinePos(int index) {
        // Bench at the origin, cable between the generator and the BatBox.
        return base.east(index==0 ? 1 : index+2);
    }
    private int inspect(String event,boolean processing) throws java.io.IOException {
        int[] eu=new int[3];
        int progress=0, fuel=0, inputs=0;
        String[] machines={"generator","batbox","macerator"};
        for (int i=0;i<3;i++) {
            var p=machinePos(i);
            check(block(p).equals(machines[i]),"Missing "+machines[i]);
            var menu=openMachine(p);
            eu[i]=menu.value(0);
            if (i==0) fuel=menu.value(4);
            if (i==2) progress=menu.value(2);
            for (var slot:menu.slots) {
                if (slot.container==getInventory() || !slot.hasItem()) continue;
                check(i==2 && slot.getContainerSlot()==0 && id(slot.getItem()).equals("raw_copper"),
                        "Unexpected item "+slot.getItem());
                inputs+=slot.getItem().getCount();
            }
            closeContainer();
        }
        int copper=count("crushed_copper");
        int spent=processing ? progress*2 : 600;
        check(count("re_battery")==1 && count("tin_cable")==2 && block(base.east(2)).equals("tin_cable"),"Wire or cell");
        int battery=EnergizedItem.charge(inventoryMenu.getSlot(slot(inventoryMenu,this,"re_battery")).getItem());
        int total=eu[0]+eu[1]+eu[2]+spent+fuel*10+battery;
        int hammer=wear("forge_hammer"), cutter=wear("cutter");
        String row=String.join("\t",event,Long.toString(world.getGameTime()),""+eu[0],""+eu[1],""+eu[2],
                ""+progress,""+fuel,""+spent,""+total,""+inputs,""+copper,""+hammer,""+cutter,""+battery);
        System.out.println("STEP trace "+row);
        if (!Files.exists(TRACE)) Files.writeString(TRACE,
                "event\ttick\tgenerator_eu\tbatbox_eu\tmill_eu\tprogress\tfuel_ticks\tused_eu\tbudget_eu\traw_in_mill\tcrushed_in_player\thammer_wear\tcutter_wear\tbattery_eu\n");
        Files.writeString(TRACE,row+"\n",java.nio.file.StandardOpenOption.APPEND);
        check(total==4000 && hammer==46 && cutter==6,"Budget or tool wear "+row);
        if (processing) {
            check(progress>0 && progress<300 && fuel>0 && inputs==1 && copper==0,"Interrupted line "+row);
        } else {
            check(progress==0 && fuel==0 && inputs==0 && copper==2,"Idle line "+row);
            check(eu[0]==0 && eu[1]+battery==2200 && eu[2]==1200,"Stored EU changed "+row);
        }
        return progress;
    }
    private int wear(String name) {
        check(count(name)==1,"Expected one "+name);
        return inventoryMenu.getSlot(slot(inventoryMenu,this,name)).getItem().getDamageValue();
    }
    private static void tickets(ServerLevel world,boolean enabled) {
        world.setChunkForced(-2,2,enabled);
        for (int x=-1;x<2;x++) for (int z=-1;z<2;z++) world.setChunkForced(x,z,enabled);
    }
    private static boolean ready(ServerLevel world) {
        for (int x=-1;x<2;x++) for (int z=-1;z<2;z++)
            if (!world.isPositionEntityTicking(new BlockPos(16*x,70,16*z))) return false;
        return world.isPositionEntityTicking(new BlockPos(-32,70,32));
    }
    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }
    private String block(BlockPos p) {
        return BuiltInRegistries.BLOCK.getKey(world.getBlockState(p).getBlock()).getPath();
    }
    private static String id(ItemStack s) { return BuiltInRegistries.ITEM.getKey(s.getItem()).getPath(); }
    private int count(String item) {
        int n=0;
        for (var s : getInventory().getNonEquipmentItems()) if (id(s).equals(item)) n+=s.getCount();
        return n;
    }
    private void mine(BlockPos pos) {
        String old=block(pos);
        setPos(pos.getX()+.5,pos.getY()+1,pos.getZ()+.5);
        world.getChunkAt(pos);
        check(hasCorrectToolForDrops(world.getBlockState(pos)),"Tool for "+old);
        check(gameMode.destroyBlock(pos) && !block(pos).equals(old),"Failed to mine "+old);
        for (var drop:world.getEntitiesOfClass(ItemEntity.class,new AABB(pos).inflate(.25))) {

            drop.setNoPickUpDelay();
            drop.playerTouch(this);
            check(!drop.isAlive(),"Leftover "+drop.getItem());
        }
    }
    private static int slot(AbstractContainerMenu menu, Starter player,String name) {
        for (int i=0;i<menu.slots.size();i++) {
            var slot=menu.getSlot(i);
            if (slot.container==player.getInventory() && id(slot.getItem()).equals(name)) return i;
        }
        throw new AssertionError("Missing ingredient "+name);
    }
    private void click(int index,int button,ContainerInput op) {
        containerMenu.clicked(index,button,op,this);
    }
    private void swap(String name) {
        if (!id(getMainHandItem()).equals(name)) click(slot(inventoryMenu,this,name),getInventory().getSelectedSlot(),ContainerInput.SWAP);
        check(id(getMainHandItem()).equals(name),"Cannot select "+name);
    }
    private void put(String name,int index,int amount) {
        var menu=containerMenu;
        check(menu.getCarried().isEmpty() && !menu.getSlot(index).hasItem(),"Occupied slot "+index);
        while (amount>0) {
            int src=slot(menu,this,name);
            click(src,0,ContainerInput.PICKUP);
            int move=Math.min(amount,menu.getCarried().getCount());
            check(move>0,"pickup "+name);
            if (move==menu.getCarried().getCount()) click(index,0,ContainerInput.PICKUP);
            else {
                for (int j=0;j<move;j++) click(index,1,ContainerInput.PICKUP);
                click(src,0,ContainerInput.PICKUP);
            }
            check(menu.getCarried().isEmpty() && id(menu.getSlot(index).getItem()).equals(name),"transfer "+name);
            amount-=move;
        }
    }
    private void craft(String target,int yield,int runs,String grid,String... names) {
        // A single digit selects an ingredient, spaces are empty slots.
        // One tool serves the entire Shift-click batch and comes back with its new damage.
        int before=count(target);
        var menu=containerMenu;
        for (int j=0;j<grid.length();j++) {
            int i=grid.charAt(j)-'1';
            if (i<0) continue;
            String name=names[i];
            put(name,j+1,name.equals("forge_hammer") || name.equals("cutter") ? 1:runs);
        }
        var output=menu.getSlot(0).getItem();
        check(id(output).equals(target) && output.getCount()==yield,"Expected "+target+" got "+output);
        click(0,0,ContainerInput.QUICK_MOVE);
        check(count(target)-before==runs*yield,"Unexpected "+target+" count "+count(target));
        for (int i=1;i<=(menu==inventoryMenu?4:9);i++) if (menu.getSlot(i).hasItem()) {
            var left=id(menu.getSlot(i).getItem());
            check(left.equals("forge_hammer") || left.equals("cutter"),"Leftover "+left);
            click(i,0,ContainerInput.QUICK_MOVE);
        }
        check(menu.getCarried().isEmpty(),"Cursor after "+target);
        System.out.println("STEP crafted "+runs*yield+" "+target);
    }

    private final Set<BlockPos> mined=new HashSet<>();
    private void dig(String kind,String product,int goal,String pick) {
        swap(pick);
        int before=count(product), broken=0;
        for (var cursor:BlockPos.betweenClosed(-14,-50,-14,14,64,14)) {
            if (count(product)>=goal) break;
            if (!block(cursor).equals(kind)) continue;
            var pos=cursor.immutable();
            check(mined.add(pos),"Double harvest "+pos);
            mine(pos);
            broken++;
        }
        System.out.println("STEP mined "+broken+" "+kind+" -> "+(count(product)-before)+" "+product+" tool="+getMainHandItem().getDamageValue());
        check(count(product)>=goal,"Insufficient "+product+" "+count(product));
    }
    private BlockPos base;
    private void bench() {
        use(base,Direction.UP);
        check(containerMenu instanceof CraftingMenu,"Failed to open table");
    }
    // There is no remote client in this fixture. Use the same provider without a
    // screen synchronizer. Screen opening is exercised in tools/client/SurvivalSurvey.
    private void localMenu(BlockPos p) {
        check(containerMenu==inventoryMenu,"menu already open");
        setPos(p.getX()+.5,p.getY()+1,p.getZ()+2);
        var provider=(net.minecraft.world.MenuProvider)world.getBlockEntity(p);
        containerMenu=Objects.requireNonNull(provider.createMenu(1,getInventory(),this));
        check(containerMenu.stillValid(this),"Out of range "+p);
    }
    // Fast-forward only the vanilla furnace, charging fuel via the real recipe and fuel logic.
    private void fire(String material,String product,int n) {
        var p=base.east();
        localMenu(p);
        check(containerMenu instanceof FurnaceMenu,"Open furnace");
        int before=count(product), spent=count("coal");
        put(material,0,n);
        put("coal",1,(n+7)/8);
        var tile=(AbstractFurnaceBlockEntity)world.getBlockEntity(p);
        int ticks=0;
        while (tile.getItem(2).getCount()<n && ticks++<n*201+2)
            AbstractFurnaceBlockEntity.serverTick(world,p,world.getBlockState(p),tile);
        check(tile.getItem(0).isEmpty() && id(tile.getItem(2)).equals(product) && tile.getItem(2).getCount()==n,"Smelt "+material+" got "+tile.getItem(2));
        click(2,0,ContainerInput.QUICK_MOVE);
        if (!tile.getItem(1).isEmpty()) click(1,0,ContainerInput.QUICK_MOVE);
        check(count(product)==before+n && tile.isEmpty(),"Collect "+product);
        closeContainer();
        System.out.println("STEP furnace "+material+" x"+n+" -> "+product+" ticks="+ticks+" coal="+(spent-count("coal")));
    }
    private void tap() {
        swap("treetap");
        BlockPos tree=null;
        for (var cursor:BlockPos.betweenClosed(-32,58,32,-17,120,47)) {
            if (block(cursor).equals("rubber_wood") && world.getBlockState(cursor).toString().contains("resin=2")) {
                tree=cursor.immutable(); break;
            }
        }
        check(tree!=null,"Wet tree missing");
        int ticks=0,uses=0;
        while (count("resin")<12 && uses<12) {
            while (!world.getBlockState(tree).toString().contains("resin=2") && ticks++<10000)
                world.getBlockState(tree).randomTick(world,tree,world.getRandom());
            check(world.getBlockState(tree).toString().contains("resin=2"),"No regrowth");
            int before=count("resin");
            var side=world.getBlockState(tree).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING);
            use(tree,side);
            check(world.getBlockState(tree).toString().contains("resin=1"),"Wet after tap");
            for (var item:world.getEntitiesOfClass(ItemEntity.class,new AABB(tree).inflate(2))) {
                if (!id(item.getItem()).equals("resin")) continue;
                item.setNoPickUpDelay();
                item.playerTouch(this);
                check(!item.isAlive(),"Leftover resin");
            }
            check(count("resin")-before>=1 && count("resin")-before<=3 && getMainHandItem().getDamageValue()==++uses,"Tap charge or yield");
        }
        check(count("resin")>=12 && uses>=4,"Resin");
        System.out.println("STEP tree "+tree+" uses="+uses+" resin="+count("resin")+" random ticks="+ticks);
    }

    private void play() throws Exception {
        check(getInventory().isEmpty() && gameMode.getGameModeForPlayer()==GameType.SURVIVAL,"empty survival spawn");
        int logs=0;
        for (var cursor:BlockPos.betweenClosed(-12,60,-12,12,100,12)) {
            BlockPos p=cursor.immutable();
            if (!block(p).equals("dark_oak_log")) continue;
            mine(p);
            check(count("dark_oak_log")==++logs,"trunk "+p+" entity ticking "+world.isPositionEntityTicking(p));
            if (logs==7) break;
        }
        check(count("dark_oak_log")==7,"did not harvest tree");
        craft("dark_oak_planks",4,7,"1","dark_oak_log");
        craft("stick",4,3,"1 1","dark_oak_planks");
        craft("crafting_table",1,1,"1111","dark_oak_planks");
        swap("crafting_table");
        base=null;
        for (var cursor:BlockPos.betweenClosed(-11,62,-11,11,90,11)) {
            var p=cursor.immutable();
            if (!block(p.below()).equals("grass_block")) continue;
            boolean open=true;
            for (int off=0;off<5;off++) if (!world.isEmptyBlock(p.east(off)) ||
                    !world.isEmptyBlock(p.east(off).above()) || !world.getBlockState(p.east(off).below()).isSolid()) open=false;
            if (open) { base=p; break; }
        }
        check(base!=null,"No work site");
        System.out.println("STEP base "+base);
        place("crafting_table",base);
        bench();
        craft("wooden_pickaxe",1,1,"111 2  2 ","dark_oak_planks","stick");
        craft("treetap",1,1," 1 1111  ","dark_oak_planks");
        closeContainer();
        dig("stone","cobblestone",15,"wooden_pickaxe");
        bench();
        craft("stone_pickaxe",1,1,"111 2  2 ","cobblestone","stick");
        craft("furnace",1,1,"1111 1111","cobblestone");
        closeContainer();
        place("furnace",base.east());
        dig("coal_ore","coal",11,"stone_pickaxe");
        dig("iron_ore","raw_iron",30,"stone_pickaxe");
        fire("raw_iron","iron_ingot",30);
        bench();
        craft("iron_pickaxe",1,1,"111 2  2 ","iron_ingot","stick");
        closeContainer();
        dig("tin_ore","tin_ore",13,"iron_pickaxe");
        dig("copper_ore","raw_copper",4,"iron_pickaxe");
        dig("redstone_ore","redstone",12,"iron_pickaxe");
        dig("gravel","flint",3,"iron_pickaxe");
        tap();
        fire("resin","rubber",12);
        fire("tin_ore","tin_ingot",13);
        fire("raw_copper","copper_ingot",3);
        swap("iron_pickaxe");
        mine(base.east());
        check(count("furnace")==1,"recover fuel-free furnace");
        bench();
        craft("forge_hammer",1,1,"11 12211 ","iron_ingot","stick");
        craft("iron_plate",1,20,"12","iron_ingot","forge_hammer");
        craft("tin_plate",1,13,"12","tin_ingot","forge_hammer");
        craft("copper_plate",1,3,"12","copper_ingot","forge_hammer");
        craft("cutter",1,1,"1 1 1 2 2","iron_plate","iron_ingot");
        craft("tin_casing",2,10,"12","tin_plate","forge_hammer");
        craft("tin_cable",3,3,"12","tin_plate","cutter");
        craft("copper_cable",2,3,"12","copper_plate","cutter");
        craft("insulated_copper_cable",1,6,"12","copper_cable","rubber");
        craft("insulated_tin_cable",1,6,"12","tin_cable","rubber");
        craft("re_battery",1,5," 1 232232","insulated_tin_cable","tin_casing","redstone");
        craft("batbox",1,1,"121333111","dark_oak_planks","insulated_tin_cable","re_battery");
        craft("machine",1,2,"1111 1111","iron_plate");
        craft("generator",1,1,"1  2  3  ","re_battery","machine","furnace");
        craft("circuit",1,1,"111232111","insulated_copper_cable","redstone","iron_plate");
        craft("macerator",1,1,"111232 4 ","flint","cobblestone","machine","circuit");
        closeContainer();
        for (var spent:List.of("iron_ingot","iron_plate","tin_ingot","tin_ore","tin_plate","copper_plate",
                "copper_ingot","rubber","tin_casing","machine","circuit","insulated_copper_cable","insulated_tin_cable"))
            check(count(spent)==0,"Unexpected leftover "+spent);
        check(count("tin_cable")==3 && count("re_battery")==1,"bare tin cable and fifth battery");
        check(wear("forge_hammer")==46,"hammer");
        check(wear("cutter")==6,"cutter");
        place("generator",base.east());
        place("tin_cable",base.east(2));
        place("batbox",base.east(3));
        place("macerator",base.east(4));
        check(world.getBlockState(base.east(3)).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)==Direction.EAST,"storage orientation "+world.getBlockState(base.east(3)));
        insert(base.east(4),"raw_copper",0);
        insert(base.east(),"coal",0);
        System.out.println("STEP generator loaded, mill loaded");
    }
    private ic2.port.MachineMenu openMachine(BlockPos p) {
        localMenu(p);
        check(containerMenu instanceof ic2.port.MachineMenu,"Open "+p+" got "+containerMenu);
        return (ic2.port.MachineMenu)containerMenu;
    }
    private void insert(BlockPos p,String item,int socket) {
        var menu=openMachine(p);
        int before=count(item);
        for (int i=0;i<menu.slots.size();i++) {
            var s=menu.getSlot(i);
            if (s.container!=getInventory() && s.getContainerSlot()==socket) {
                put(item,i,1);
                check(count(item)==before-1 && s.getItem().getCount()==1,"insert "+item);
                closeContainer();
                return;
            }
        }
        throw new AssertionError("No input "+p);
    }
    private void takeBattery(int socket,int expected) {
        var menu=openMachine(base.east(3));
        for (int i=0;i<menu.slots.size();i++) {
            var s=menu.getSlot(i);
            if (s.container==getInventory() || s.getContainerSlot()!=socket) continue;
            check(id(s.getItem()).equals("re_battery") && s.getItem().getCount()==1,"Missing battery");
            check(EnergizedItem.charge(s.getItem())==expected,"Charge after transfer "+s.getItem());
            check(menu.value(0)==2200-expected && count("re_battery")==0,"BatBox balance");
            click(i,0,ContainerInput.QUICK_MOVE);
            click(i,0,ContainerInput.QUICK_MOVE);
            check(!s.hasItem() && count("re_battery")==1,"Double collection");
            closeContainer();
            return;
        }
        throw new AssertionError("Missing socket "+socket);
    }
    private void collect() {
        int eu=0;
        check(count("crushed_copper")==0,"Unprocessed output");
        for (int off=1;off<=3;off++) {
            var p=machinePos(off-1);
            var menu=openMachine(p);
            System.out.println("STEP after "+ticks+" "+block(p)+" energy="+menu.value(0));
            eu+=menu.value(0);
            for (int i=0;i<menu.slots.size();i++) {
                var slot=menu.getSlot(i);
                if (slot.container==getInventory() || !slot.hasItem()) continue;
                check(off==3 && id(slot.getItem()).equals("crushed_copper") && slot.getItem().getCount()==2,
                        "Unexpected machine stack "+slot.getItem());
                click(i,0,ContainerInput.QUICK_MOVE);
                check(!slot.hasItem() && count("crushed_copper")==2,"retrieval");
                click(i,0,ContainerInput.QUICK_MOVE);
            }
            closeContainer();
        }
        check(eu==3400 && count("crushed_copper")==2,"machine balance "+eu+" output "+count("crushed_copper"));
    }
    private void place(String item,BlockPos p) {
        int before=count(item);
        swap(item);
        use(p.below(),Direction.UP);
        check(block(p).equals(item) && count(item)==before-1,"Placement "+item+" at "+p);
    }
    private void use(BlockPos p,Direction face) {
        setPos(p.getX()+.5+1.5*face.getStepX(),p.getY()+1,p.getZ()+.5+1.5*face.getStepZ()+(face==Direction.UP?1.5:0));
        setYRot(id(getMainHandItem()).equals("batbox") ? 90 : 180);
        setYHeadRot(getYRot());
        setXRot(0);
        var hit=Vec3.atCenterOf(p).add(.5*face.getStepX(),.5*face.getStepY(),.5*face.getStepZ());
        var result=gameMode.useItemOn(this,world,getMainHandItem(),InteractionHand.MAIN_HAND,
                new BlockHitResult(hit,face,p,false));
        check(result.consumesAction(),"Use "+p+" with "+getMainHandItem()+" result "+result);
    }
}
