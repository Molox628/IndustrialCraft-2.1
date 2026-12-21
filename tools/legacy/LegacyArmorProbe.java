package ic2.legacy;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;

/** Stand-alone Forge 2859 armour observations. F, L, C and H are the four slots in inventory order. */
@Mod(modid="ic2_armor_probe", name="IC2 armour observations", version="1",
        dependencies="required-after:ic2", acceptableRemoteVersions="*", serverSideOnly=true)
public final class LegacyArmorProbe {
    private final List<String> rows = new ArrayList<>();
    private Object manager, player, empty;
    private List<Object> slots;
    private static final String[] PART = {"boots","leggings","chestplate","helmet"};
    private static Object call(Object object, String name, Object... args) throws Exception {
        Class<?> type = object instanceof Class ? (Class<?>)object : object.getClass();
        for (Method method : type.getMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount() != args.length) continue;
            try { return method.invoke(object, args); }
            catch (IllegalArgumentException ignored) { }
        }
        throw new NoSuchMethodException(type.getName() + "." + name);
    }
    private static Object constant(String type, String field) throws Exception {
        return Class.forName(type).getField(field).get(null);
    }
    private static Object field(Object instance, String name) throws Exception {
        return instance.getClass().getField(name).get(instance);
    }

    private int[] equip(String layout, int charge) throws Exception {
        int[] initial = new int[4];
        for (int i=0;i<4;i++) {
            char piece = layout.charAt(i);
            if (piece=='-') {
                slots.set(i, empty);
                continue;
            }
            String kind = piece=='N' ? "nano" : piece=='Q' ? "quantum" : i==0 ? "rubber" : "hazmat";
            Object stack = call(constant("ic2.core.ref.ItemName",kind+"_"+PART[i]),"getItemStack");
            slots.set(i,stack);
            if (piece!='H') initial[i] = ((Number)call(manager,"charge",stack,(double)charge,Integer.MAX_VALUE,true,false)).intValue();
        }
        return initial;
    }

    private void write(String layout, Object charge, String type, float size, float remaining, int[] initial) throws Exception {
        StringBuilder out = new StringBuilder(layout+"\t"+charge+"\t"+type+"\t"+size+"\t"+remaining);
        for (int i=0;i<4;i++) {
            Object stack=slots.get(i);
            char piece=layout.charAt(i);
            int cost=piece=='-' ? 0 : piece=='H' ? (Integer)call(stack,"func_77952_i")
                    : initial[i]-((Number)call(manager,"getCharge",stack)).intValue();
            out.append('\t').append(cost);
        }
        rows.add(out.toString());
    }

    private void hit(String layout, int charge, String type, String id, float damage) throws Exception {
        int[] initial=equip(layout,charge);
        Object source=constant(id.startsWith("field_") ? "net.minecraft.util.DamageSource" : "ic2.core.IC2DamageSource",id);
        Class<?> armor=Class.forName("net.minecraftforge.common.ISpecialArmor$ArmorProperties");
        float remaining=((Number)call(armor,"applyArmor",player,slots,source,(double)damage)).floatValue();
        write(layout,charge,type,damage,remaining,initial);
    }

    private void cappedQuantum(int[] initial) throws Exception {
        for (float damage : new float[]{8,10,20,40}) {
            equip("QQQQ",0);
            for(int i=0;i<4;i++) call(manager,"charge",slots.get(i),(double)initial[i],Integer.MAX_VALUE,true,false);
            Object source=constant("net.minecraft.util.DamageSource","field_76367_g");
            Class<?> armor=Class.forName("net.minecraftforge.common.ISpecialArmor$ArmorProperties");
            float remaining=((Number)call(armor,"applyArmor",player,slots,source,(double)damage)).floatValue();
            write("QQQQ",initial[0]+","+initial[1]+","+initial[2]+","+initial[3],"cactus",damage,remaining,initial);
        }
    }

    private void fall(String layout,int charge,float distance) throws Exception {
        int[] initial=equip(layout,charge);
        Class<?> living=Class.forName("net.minecraft.entity.EntityLivingBase");
        Object event=Class.forName("net.minecraftforge.event.entity.living.LivingFallEvent")
                .getConstructor(living,float.class,float.class).newInstance(player,distance,1f);
        boolean cancelled=(Boolean)call(constant("net.minecraftforge.common.MinecraftForge","EVENT_BUS"),"post",event);
        write(layout,charge,"fallEvent",distance,cancelled?0f:distance,initial);
    }

    private Object charged(String id, int amount) throws Exception {
        if (id.equals("-")) return empty;
        Object stack=call(constant("ic2.core.ref.ItemName",id),"getItemStack");
        call(manager, "charge",stack,(double)amount,Integer.MAX_VALUE,true,false);
        return stack;
    }

    private int energy(Object stack) throws Exception {
        return ((Number)call(manager, "getCharge",stack)).intValue();
    }

    private void wearables(Object world) throws Exception {
        List<String> report = new ArrayList<>();
        report.add("item\tsource\taction\tinitial\tpackBefore\tcreative\ttick\tkeys\tground\teu\tpackAfter\tactive\thud\ttimer\tvy");
        Object keyboard=constant("ic2.core.IC2","keyboard");
        Object hand=Class.forName("net.minecraft.util.EnumHand").getEnumConstants()[0];
        Object caps=field(player,"field_71075_bZ");
        Object stone=call(constant("net.minecraft.init.Blocks","field_150348_b"),"func_176223_P");
        Object pos=Class.forName("net.minecraft.util.math.BlockPos").getConstructor(int.class,int.class,int.class).newInstance(0,64,0);
        call(player,"func_70107_b",0.5,64.0,0.5);
        for(String id:new String[]{"drill","diamond_drill","iridium_drill","chainsaw"})
            for(String pack:new String[]{"batpack","advanced_batpack","energy_pack","lappack"})
                for(String action:new String[]{"idle","rightClick","mine"})
                    for(int charge:new int[]{0,1000})
                        for(boolean creative:new boolean[]{false,true}) {
                            caps.getClass().getField("field_75098_d").setBoolean(caps,creative);
                            equip("----",0);
                            Object stack=charged(id,charge), source=charged(pack,42123);
                            Object item=call(stack,"func_77973_b");
                            slots.set(2,source);
                            call(player,"func_184611_a",hand,stack);
                            if (action.equals("rightClick")) call(item,"func_77659_a",world,player,hand);
                            if (action.equals("mine")) call(item,"func_179218_a",stack,world,stone,pos,player);
                            if (action.equals("idle")) for(int tick=0;tick<10;tick++) {
                                call(call(source,"func_77973_b"),"onArmorTick",world,player,source);
                                call(item,"func_77663_a",stack,world,player,0,true);
                            }
                            report.add(id+"\t"+pack+"\t"+action+"\t"+charge+"\t42123\t"+(creative?1:0)
                                +"\t0\t0\t1\t"+energy(stack)+"\t"+energy(source)+"\t0\t0\t0\t0");
                        }
        caps.getClass().getField("field_75098_d").setBoolean(caps,false);
        call(player,"func_184611_a",hand,empty);
        for(String id:new String[]{"nightvision_goggles","nano_helmet","quantum_helmet","jetpack_electric","quantum_chestplate","nano_chestplate"}) {
            boolean flight=id.endsWith("chestplate")||id.equals("jetpack_electric");
            equip("----",0);
            int start = flight ? 1300 : 120;
            Object stack=charged(id,start);
            Object item=call(stack,"func_77973_b");
            slots.set(flight?2:3,stack);
            if (id.equals("nano_chestplate"))
                call(Class.forName("ic2.core.item.armor.jetpack.JetpackHandler"),"setJetpackAttached",stack,true);
            for(int tick=0;tick<52;tick++) {
                int keys=flight ? (tick<4?16:tick<16?24:tick==27||tick==40?24:0)
                        : (tick<3?73:tick<40?65:tick<42?9:0);
                boolean ground=flight && (tick<1 || tick==27 || tick==50);
                player.getClass().getField("field_70122_E").setBoolean(player,ground);
                player.getClass().getField("field_70181_x").setDouble(player,0);
                call(keyboard,"processKeyUpdate",player,keys);
                if(flight) {
                    Object pack=call(Class.forName("ic2.core.item.armor.jetpack.JetpackHandler"),"getJetpack",stack);
                    call(Class.forName("ic2.core.item.armor.jetpack.JetpackLogic"),"onArmorTick",world,player,stack,pack);
                } else call(item,"onArmorTick",world,player,stack);
                Object tag=call(stack,"func_77978_p");
                boolean active=(Boolean)call(tag,"func_74767_n",flight?"hoverMode":id.equals("nightvision_goggles")?"active":"Nightvision");
                int hud=((Number)call(tag,"func_74765_d","HudMode")).intValue();
                int timer=((Number)call(tag,"func_74771_c","toggleTimer")).intValue();
                report.add(id+"\t-\t"+(flight?"fly":"helmet")+"\t"+start+"\t0\t0\t"+tick+"\t"+keys+"\t"+(ground?1:0)+"\t"
                        +energy(stack)+"\t0\t"+(active?1:0)+"\t"+hud+"\t"+timer+"\t"+field(player,"field_70181_x"));
            }
            call(keyboard,"processKeyUpdate",player,0);
        }
        Files.write(Paths.get("wearables.tsv"),report,StandardCharsets.UTF_8);
    }

    private Object airCell(int amount, int count) throws Exception {
        Object cell=call(constant("ic2.core.ref.ItemName","fluid_cell"),"getItemStack");
        Object handler=call(Class.forName("net.minecraftforge.fluids.FluidUtil"),"getFluidHandler",cell);
        Object air=call(constant("ic2.core.ref.FluidName","air"),"getInstance");
        Object tank=Class.forName("net.minecraftforge.fluids.FluidStack")
                .getConstructor(Class.forName("net.minecraftforge.fluids.Fluid"),int.class).newInstance(air,amount);
        call(handler,"fill",tank,true);
        cell=call(handler,"getContainer");
        call(cell,"func_190920_e",count);
        return cell;
    }

    @SuppressWarnings("unchecked")
    private void support(Object world) throws Exception {
        List<Object> inventory=(List<Object>)field(field(player,"field_71071_by"),"field_70462_a");
        List<String> report=new ArrayList<>();
        report.add("helmet\tair\teu\tfood\tcans\troom\tfirstMb\tsecondMb\tstack\tairAfter\teuAfter\tfoodAfter"
                +"\tcansAfter\ttinsAfter\temptyCells\tfirstAfter\tsecondAfter\tgasAfter");
        Object food=call(player,"func_71024_bL");
        for(boolean room:new boolean[]{false,true}) {
            for(int air:new int[]{-10,0,99,100,101}) {
                for(int[] cells:new int[][]{{1000,0,1},{1000,1000,1},{1000,0,2},{6,0,1},{7,0,1},{1000,333,1},{333,1000,1}}) {
                    testSupport(report,world,inventory,food,"H",air,0,20,0,room,cells[0],cells[1],cells[2]);
                }
            }
            for(int air:new int[]{0,99,100,300}) for(int power:new int[]{0,999,1000,2000}) for(int cans:new int[]{4,5})
                testSupport(report,world,inventory,food,"Q",air,power,16,cans,room,0,0,0);
        }
        Files.write(Paths.get("life-support.tsv"),report,StandardCharsets.UTF_8);
    }

    private void testSupport(List<String> report,Object world,List<Object> inventory,Object food,String helmet,
                             int air,int power,int hunger,int cans,boolean room,int first,int second,int count) throws Exception {
        Object filler=call(constant("ic2.core.ref.ItemName","drill"),"getItemStack");
        java.util.Collections.fill(inventory,room?empty:filler);
        if (first>0) inventory.set(0,airCell(first,count));
        if (second>0) inventory.set(1,airCell(second,1));
        if (cans>0) {
            Object full=call(constant("ic2.core.ref.ItemName","filled_tin_can"),"getItemStack");
            call(full,"func_190920_e",cans);
            inventory.set(0,full);
        }
        call(food,"func_75114_a",hunger);
        call(player,"func_70050_g",air);
        equip("---"+helmet,power);
        Object cap=slots.get(3);
        call(call(cap,"func_77973_b"),"onArmorTick",world,player,cap);
        int full=0,tins=0,shells=0,total=0;
        int[] remaining=new int[2];
        for(int slot=0;slot<inventory.size();slot++) {
            Object item=inventory.get(slot);
            if(item==filler || (Boolean)call(item,"func_190926_b")) continue;
            int size=(Integer)call(item,"func_190916_E");
            Object type=call(item,"func_77973_b");
            if(type==call(constant("ic2.core.ref.ItemName","filled_tin_can"),"getInstance")) full+=size;
            else if(type==call(constant("ic2.core.ref.ItemName","crafting"),"getInstance")) tins+=size;
            else if(type==call(constant("ic2.core.ref.ItemName","fluid_cell"),"getInstance")) {
                Object liquid=call(Class.forName("net.minecraftforge.fluids.FluidUtil"),"getFluidContained",item);
                int mb=liquid==null?0:(Integer)field(liquid,"amount");
                if(mb==0) shells+=size;
                if(slot<2) remaining[slot]=mb;
                total+=mb*size;
            } else throw new AssertionError("Unexpected life-support return "+item);
        }
        report.add(helmet+"\t"+air+"\t"+power+"\t"+hunger+"\t"+cans+"\t"+(room?1:0)+"\t"+first+"\t"+second+"\t"+count
                +"\t"+call(player,"func_70086_ai")+"\t"+(helmet.equals("H")?0:energy(cap))+"\t"+call(food,"func_75116_a")
                +"\t"+full+"\t"+tins+"\t"+shells+"\t"+remaining[0]+"\t"+remaining[1]+"\t"+total);
    }

    @Mod.EventHandler @SuppressWarnings("unchecked")
    public void start(FMLServerStartedEvent event) throws Exception {
        if (!Files.isRegularFile(Paths.get("crafting.scratch"))) throw new IllegalStateException("Test profile only");
        Object world=call(Class.forName("net.minecraftforge.common.DimensionManager"),"getWorld",0);
        player=call(Class.forName("net.minecraftforge.common.util.FakePlayerFactory"),"getMinecraft",world);
        // Fire immunity sends a potion packet. Buffer it on an unconnected NetworkManager.
        Class<?> direction=Class.forName("net.minecraft.network.EnumPacketDirection");
        Class<?> network=Class.forName("net.minecraft.network.NetworkManager");
        Object sink=network.getConstructor(direction).newInstance(direction.getEnumConstants()[0]);
        Class.forName("net.minecraft.network.NetHandlerPlayServer")
                .getConstructor(Class.forName("net.minecraft.server.MinecraftServer"),network,
                        Class.forName("net.minecraft.entity.player.EntityPlayerMP"))
                .newInstance(call(world,"func_73046_m"),sink,player);
        slots=(List<Object>)field(field(player,"field_71071_by"),"field_70460_b");
        empty=constant("net.minecraft.item.ItemStack","field_190927_a");
        manager=constant("ic2.api.item.ElectricItem","manager");
        rows.add("slots\tcharge\tcase\tamount\tremaining\tfeet\tlegs\tchest\thead");
        for (String layout:new String[]{"----","N---","--N-","Q---","--Q-","NNNN","QQQQ","NQNQ","QNQN","H---","HHHH","HHHQ","QQQH","HNQN"}) {
            for (int amount:new int[]{0,199,200,799,800,4999,5000,19999,20000,100000,1000000}) {
                for (float damage:new float[]{.5f,1f,2f,4f,8f,10f,20f,40f}) hit(layout,amount,"cactus","field_76367_g",damage);
            }
            hit(layout,100000,"fall","field_76379_h",10);
            hit(layout,100000,"fire","field_76372_a",8);
            hit(layout,100000,"burning","field_76370_b",8);
            hit(layout,100000,"lava","field_76371_c",8);
            hit(layout,100000,"magic","field_76376_m",8);
            hit(layout,100000,"drowning","field_76369_e",8);
            hit(layout,100000,"generic","field_76377_j",8);
            hit(layout,100000,"inWall","field_76368_d",8);
            hit(layout,100000,"electricity","electricity",8);
            hit(layout,100000,"radiation","radiation",8);
            hit(layout,100000,"nuke","nuke",8);
        }
        for (String layout:new String[]{"N---","Q---","H---"}) for (int charge:new int[]{0,4000,100000})
            for (float distance:new float[]{2,3,3.5f,4,6,10.5f,11,12,15,16,20}) fall(layout,charge,distance);
        for (int amount:new int[]{0,1,799,800,1500,4000,19999,20000,20001,40000})
            hit("HHHQ",amount,"electricity","electricity",8);
        for(int slot=0;slot<4;slot++) for(int amount:new int[]{799,800,1600,3200,8000}) {
            int[] initial={100000,100000,100000,100000};
            initial[slot]=amount;
            cappedQuantum(initial);
        }
        for(int[] initial:new int[][]{{100000,800,3200,1600},{800,1600,2400,3200},{2400,4800,8000,2400},
                {2400,4000,8000,2400},{3200,4000,8000,2400}}) cappedQuantum(initial);
        Files.write(Paths.get("armor.tsv"),rows,StandardCharsets.UTF_8);
        wearables(world);
        support(world);
        Files.createFile(Paths.get("crafting.pass"));
    }
}
