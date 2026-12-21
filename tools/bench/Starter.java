package ic2test.start;

import com.mojang.authlib.GameProfile;
import dev.architectury.event.events.common.TickEvent;
import java.util.*;
import java.nio.file.*;
import java.io.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.minecraft.stats.Stat;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** Isolated survival inventory, a physical table and the vanilla recipe book placement path. */
final class Starter extends ServerPlayer {
    static final BlockPos POS = new BlockPos(8,209,8);
    private static boolean done;
    private final ServerLevel world;
    private final PrintWriter out;
    private String actual;
    private static final Set<String> TOOLS=Set.of("ic2:forge_hammer","ic2:cutter");

    private Starter(ServerLevel world, PrintWriter writer) {
        super(world.getServer(),world,new GameProfile(UUID.randomUUID(),"TableTrial"),ClientInformation.createDefault());
        this.world=world;
        this.out=writer;
        connection=new ServerGamePacketListenerImpl(world.getServer(),new net.minecraft.network.Connection(PacketFlow.SERVERBOUND),
            this, CommonListenerCookie.createInitial(getGameProfile(),false)) {
            @Override public void send(Packet<?> message) {}
        };
        setPos(8.5,209,9.5);
    }
    @Override public GameType gameMode() { return GameType.SURVIVAL; }
    @Override public void awardStat(Stat<?> ignored,int amount) {}

    static void register() {
        if(!Files.isRegularFile(Path.of("bench.tsv")))return;
        TickEvent.SERVER_POST.register(server->{
            if(done)return;
            done=true;
            try(var writer=new PrintWriter(Files.newBufferedWriter(Path.of("out.tsv")))){
                var world=server.overworld();
                world.getChunkAt(POS);
                require(world.isEmptyBlock(POS),"invalid test position");
                world.setBlockAndUpdate(POS,Blocks.CRAFTING_TABLE.defaultBlockState());
                var who=new Starter(world,writer);
                writer.println("legacy\tmodern\toutput\tmode\tcopies\tstatus\tbalance");
                for(var line:Files.readAllLines(Path.of("bench.tsv")))who.sample(line.split("\t",-1));
                System.out.println("IC2_BENCH_DONE");
            } catch(Throwable ex){ex.printStackTrace();}
            System.out.println("IC2_BENCH_END");
        });
    }

    private static void require(boolean condition,String reason) {
        if(!condition)throw new IllegalStateException(reason);
    }
    private static String key(ItemStack stack){
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }
    private static ItemStack item(String id){
        return id.equals("-")?ItemStack.EMPTY:BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).orElseThrow().getDefaultInstance();
    }
    private static void account(Map<String,Integer> totals,ItemStack stack){
        if(stack.isEmpty())return;
        require(stack.getCount()<=stack.getMaxStackSize(),"oversize "+stack);
        String id=key(stack);
        totals.merge(TOOLS.contains(id)?id+"@"+stack.getDamageValue():id,stack.getCount(),Integer::sum);
    }
    private List<ItemEntity> loose(){
        return world.getEntitiesOfClass(ItemEntity.class,new AABB(POS).inflate(5),x->!x.isRemoved());
    }
    private Map<String,Integer> inventory(){
        Map<String,Integer> result=new TreeMap<>();
        for(int i=0;i<getInventory().getContainerSize();i++)account(result,getInventory().getItem(i));
        require(loose().isEmpty(),"unexpected item entity");
        require(containerMenu.getCarried().isEmpty(),"unexpected cursor item");
        return result;
    }
    private void sample(String[] data){
        var grid=new ArrayList<ItemStack>();
        for(int j=5;j<14;j++)grid.add(item(data[j]));
        var input=CraftingInput.of(3,3,grid);
        var holder=world.recipeAccess().getRecipeFor(RecipeType.CRAFTING,input,world).orElseThrow();
        actual=holder.id().identifier().toString();
        var displays=new ArrayList<>();
        world.getServer().getRecipeManager().listDisplaysForRecipe(holder.id(),displays::add);
        boolean hidden=Boolean.parseBoolean(data[3]);
        if(hidden!=displays.isEmpty()) log(data,"book-state",0,"diff","hidden="+hidden+" displays="+displays.size());
        execute(data,grid,holder,"manual",1);
        execute(data,grid,holder,"full",1);
        if(!displays.isEmpty()){
            execute(data,grid,holder,"book",1);
            execute(data,grid,holder,"book-short",1);
        }
        boolean canRepeat=grid.stream().allMatch(x->x.isEmpty()||TOOLS.contains(key(x))||x.getMaxStackSize()>=3);
        if(canRepeat){
            boolean hasTool=grid.stream().anyMatch(x->TOOLS.contains(key(x)));
            execute(data,grid,holder,hasTool&&Boolean.parseBoolean(data[4])?"consumed":"shift",3);
            if(hasTool&&!Boolean.parseBoolean(data[4])){
                execute(data,grid,holder,"worn",3);
                if(nugget(grid)!=null)execute(data,grid,holder,"worn-followup",3);
            }
            if(!displays.isEmpty()&&grid.stream().noneMatch(x->TOOLS.contains(key(x))))
                execute(data,grid,holder,"book-all",3);
        }
    }
    private static String nugget(List<ItemStack> grid){
        var ingredients=grid.stream().filter(s->!s.isEmpty()).map(Starter::key).toList();
        if(ingredients.size()!=2||!ingredients.contains("ic2:forge_hammer"))return null;
        for(String metal:List.of("copper","iron","gold"))
            if(ingredients.contains("minecraft:"+metal+"_ingot"))return "minecraft:"+metal+"_nugget";
        return null;
    }
    private void log(String[] data,String mode,int times,String state,String explanation){
        out.println(String.join("\t",data[0],actual,data[1]+"*"+data[2],mode,""+times,state,
            explanation.replace('\t',' ').replace('\n',' ')));
    }
    private void execute(String[] data,List<ItemStack> grid,RecipeHolder<CraftingRecipe> holder,String mode,int repeats){
        try{
            getInventory().clearContent();
            boolean book=mode.startsWith("book");
            boolean consumes=Boolean.parseBoolean(data[4]);
            boolean spent=mode.equals("consumed") || mode.startsWith("worn");
            int batches=spent?1:repeats;
            boolean shortBook=mode.equals("book-short"), skipped=false;
            var supplied=new TreeMap<String,Integer>();
            var backup=new ArrayList<ItemStack>();
            if(mode.equals("full"))for(int i=0;i<36;i++)getInventory().setItem(i,item("minecraft:barrier").copyWithCount(64));
            var menu=new CraftingMenu(1,getInventory(),ContainerLevelAccess.create(world,POS));
            containerMenu=menu;
            require(menu.stillValid(this),"invalid table");
            int count=Integer.parseInt(data[2]);
            var expected=new TreeMap<String,Integer>();
            var result=item(data[1]);
            expected.put(TOOLS.contains(data[1])?data[1]+"@0":data[1],count*batches);
            for(int i=0;i<9;i++){
                var original=grid.get(i);
                if(original.isEmpty())continue;
                String id=key(original);
                var sample=original.copyWithCount(TOOLS.contains(id)?1:repeats);
                if(shortBook&&!skipped){skipped=true;continue;}
                if(mode.startsWith("worn")&&TOOLS.contains(id))sample.setDamageValue(sample.getMaxDamage()-1);
                account(supplied,sample);
                if(spent&&!TOOLS.contains(id))account(expected,original.copyWithCount(repeats-batches));
                if(!consumes){
                    if(TOOLS.contains(id)&&!spent)expected.merge(id+"@"+batches,1,Integer::sum);
                    if(Set.of("minecraft:milk_bucket","minecraft:water_bucket","minecraft:lava_bucket").contains(id))
                        expected.merge("minecraft:bucket",batches,Integer::sum);
                    if(id.equals("ic2:coolant_cell"))expected.merge("ic2:fluid_cell",batches,Integer::sum);
                }
                if(book){
                    getInventory().add(sample);
                    require(sample.isEmpty(),"input did not fit");
                }else menu.getSlot(1+i).setByPlayer(sample);
            }
            if(book){
                var state=menu.handlePlacement(repeats>1,false,holder,world,getInventory());
                if(shortBook){
                    require(state==RecipeBookMenu.PostPlaceAction.PLACE_GHOST_RECIPE,"short placement "+state);
                    require(!menu.getSlot(0).hasItem(),"short input offered output");
                    menu.clicked(0,0,ContainerInput.QUICK_MOVE,this);
                    closeContainer();
                    require(inventory().equals(supplied),"failed placement changed inventory");
                    log(data,mode,0,"pass",supplied.toString());
                    return;
                }
                require(state==RecipeBookMenu.PostPlaceAction.NOTHING,"placement "+state);
            }
            var preview=menu.getSlot(0).getItem().copy();
            require(preview.is(result.getItem())&&preview.getCount()==count,"preview "+preview);
            if(mode.equals("full")){
                var unchanged=inventory();
                for(int i=0;i<10;i++)backup.add(menu.getSlot(i).getItem().copy());
                for(int tryNo=0;tryNo<2;tryNo++){
                    menu.clicked(0,0,ContainerInput.QUICK_MOVE,this);
                    for(int i=0;i<10;i++)require(ItemStack.matches(menu.getSlot(i).getItem(),backup.get(i)),"changed slot "+i+" while full");
                    require(inventory().equals(unchanged),"full inventory changed");
                }
                getInventory().clearContent();
            }
            menu.clicked(0,0,ContainerInput.QUICK_MOVE,this);
            String next=mode.startsWith("worn")?nugget(grid):null;
            if(next!=null){
                var offer=menu.getSlot(0).getItem();
                require(key(offer).equals(next)&&offer.getCount()==9,"vanilla follow-up preview "+offer);
                var remaining=inventory();
                for(var slot:menu.getInputGridSlots())account(remaining,slot.getItem());
                require(remaining.equals(expected),"first Shift-click touched the next recipe "+remaining);
                if(mode.equals("worn-followup")){
                    // A fresh click intentionally selects the newly offered vanilla recipe.
                    menu.clicked(0,0,ContainerInput.QUICK_MOVE,this);
                    require(!menu.getSlot(0).hasItem(),"nuggets still offered after two ingots");
                    String ingot=next.replace("_nugget","_ingot");
                    require(expected.remove(ingot)==2,"follow-up missing inputs");
                    expected.put(next,18);
                    menu.clicked(0,0,ContainerInput.QUICK_MOVE,this);
                }
            }else{
                require(!menu.getSlot(0).hasItem(),"unconsumed output "+menu.getSlot(0).getItem());
                menu.clicked(0,0,ContainerInput.QUICK_MOVE,this);
            }
            closeContainer();
            var seen=inventory();
            require(expected.equals(seen),"expected "+expected+" found "+seen);
            log(data,mode,batches,"pass",seen.toString());
        }catch(Exception|AssertionError e){
            log(data,mode,repeats,"diff",e.toString());
            if(containerMenu!=inventoryMenu)closeContainer();
            for(var it:loose())it.discard();
        }
    }
}
