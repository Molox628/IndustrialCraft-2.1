package ic2.legacy;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Constructor;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;

/** Run only in a disposable server. The original IC2 jar supplies every recipe and mutation. */
@Mod(modid="ic2_terrain_probe", name="IC2 terrain and barrels", version="1",
        dependencies="required-after:ic2", acceptableRemoteVersions="*", serverSideOnly=true)
public final class LegacyTerrainProbe {
    private Object world;
    private final List<String> rows = new ArrayList<>();
    private Constructor<?> point;
    private Class<?> block;

    private static Object call(Object receiver,String name,Object... args) throws Exception {
        Class<?> type=receiver instanceof Class ? (Class<?>)receiver : receiver.getClass();
        for (Method method : type.getMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount()!=args.length) continue;
            try { return method.invoke(receiver,args); }
            catch (IllegalArgumentException ignored) {}
        }
        throw new NoSuchMethodException(type.getName()+"."+name);
    }

    private static Field field(Object instance,String name) throws NoSuchFieldException {
        for (Class<?> type=instance.getClass();type!=null;type=type.getSuperclass()) {
            try {
                Field out=type.getDeclaredField(name);
                out.setAccessible(true);
                return out;
            } catch (NoSuchFieldException ignored) {}
        }
        throw new NoSuchFieldException(name);
    }

    private static Object stack(String id,String variant) throws Exception {
        return call(Class.forName("ic2.api.item.IC2Items"),"getItem",id,variant);
    }

    private void flush(String file) throws Exception {
        Files.write(Paths.get(file),rows,StandardCharsets.UTF_8);
        rows.clear();
    }

    private void brew(int type,int count,int wheat,int hops,int stage,int age) throws Exception {
        Class<?> tile=Class.forName("ic2.core.block.TileEntityBarrel");
        Object tank=tile.newInstance();
        field(tank,"type").setInt(tank,type);
        field(tank,"boozeAmount").setInt(tank,count);
        field(tank,"wheatCount").setByte(tank,(byte)wheat);
        field(tank,"hopsCount").setByte(tank,(byte)hops);
        field(tank,"timeRatio").setByte(tank,(byte)stage);
        field(tank,"age").setInt(tank,age);
        int packed=(Integer)call(tank,"calculateMetaValue");
        Object moved=tile.getConstructor(int.class).newInstance(packed);
        if (!(Boolean)call(tank,"drainLiquid",1)) throw new AssertionError("pour");
        rows.add(type+"\t"+count+"\t"+wheat+"\t"+hops+"\t"+stage+"\t"+age+"\t"+packed
                +"\t"+call(tank,"calculateMetaValue")+"\t"+field(tank,"age").getInt(tank)
                +"\t"+field(moved,"age").getInt(moved)+"\t"+field(moved,"opened").getBoolean(moved));
    }

    private void barrels() throws Exception {
        rows.add("type\tamount\twheat\thops\tstage\tage\tpacked\tafter\tageAfter\tageMoved\topenedMoved");
        for (int[] ratio : new int[][]{{0,0},{1,0},{0,1},{2,1},{3,1},{4,1},{5,1},{5,2},{1,1},
                {1,2},{1,3},{1,4},{1,5},{2,4},{2,8},{64,63},{64,64}}) {
            for (int amount:new int[]{1,2,4,5,6,12,24,32}) for (int stage=0;stage<=5;stage++)
                brew(1,amount,ratio[0],ratio[1],stage,79);
        }
        Object barrel=Class.forName("ic2.core.block.TileEntityBarrel").newInstance();
        for (int n=1;n<=32;n++) {
            int needed=(Integer)call(barrel,"timeNedForRum",n);
            for (int age:new int[]{0,1,600,601,needed/2,needed-1,needed,needed*2}) brew(2,n,0,0,0,age);
        }
        flush("barrel.tsv");
    }

    private Object at(int x,int y,int z) throws Exception { return point.newInstance(x+8,y+180,z+8); }
    private void set(int x,int y,int z,int id) throws Exception {
        Object state=call(call(block,"func_149729_e",id),"func_176223_P");
        call(world,"func_180501_a",at(x,y,z),state,2);
    }
    private int get(int x,int y,int z) throws Exception {
        return (Integer)call(block,"func_149682_b",call(call(world,"func_180495_p",at(x,y,z)),"func_177230_c"));
    }

    private void plot(String chip,String name,int runs,int bottom,int... column) throws Exception {
        for (int x=-2;x<=2;x++) for(int z=-2;z<=2;z++)
            for(int y=-4;y<=7;y++) if (get(x,y,z)!=0) set(x,y,z,0);
        // Desertification looks for dirt down to the build floor, even beneath an apparently bare surface.
        for(int y=-180;y< -4;y++) if (get(0,y,0)!=0) set(0,y,0,0);
        for(int i=0;i<column.length;i++) set(0,bottom+i,0,column[i]);
        if (name.equals("deep")) for (int d=-1;d<=1;d+=2) {
            set(d,0,0,1);set(d,1,0,78);set(0,0,d,1);set(0,1,d,78);
        }
        if (name.equals("tree")) set(1,0,0,18);
        if (name.equals("fungus")) for (int x=-1;x<=0;x++) for (int z=-1;z<=0;z++) set(x,0,z,3);
        Object stack=stack("tfbp",chip);
        Object item=call(stack,"func_77973_b");
        ((Random)field(world,"field_73012_v").get(world)).setSeed(42L);
        for(int run=1;run<=runs;run++) {
            boolean result=(Boolean)call(item,"terraform",stack,world,at(0,0,0));
            StringBuilder out=new StringBuilder();
            out.append(chip).append('\t').append(name).append('\t').append(run)
                    .append('\t').append(call(item,"getConsume",stack)).append('\t').append(call(item,"getRange",stack))
                    .append('\t').append(result);
            for(int y=-3;y<=3;y++) out.append('\t').append(get(0,y,0));
            out.append('\t').append(get(-1,0,-1)).append('\t').append(get(1,1,0));
            Object top=call(world,"func_180495_p",at(0,1,0));
            out.append('\t').append(call(call(top,"func_177230_c"),"func_176201_c",top));
            for(int x=-1;x<=0;x++) for(int z=-1;z<=0;z++)
                out.append('\t').append(get(x,0,z)).append(',').append(get(x,1,z));
            rows.add(out.toString());
        }
    }

    private void terrain() throws Exception {
        point=Class.forName("net.minecraft.util.math.BlockPos").getConstructor(int.class,int.class,int.class);
        block=Class.forName("net.minecraft.block.Block");
        rows.add("chip\tcase\trun\teu\trange\tsuccess\t-3\t-2\t-1\t0\t1\t2\t3\tnw\teast1\tmeta1\tnw01\tw01\tn01\tc01");
        plot("blank","blank",1,0,1);
        plot("chilling","lake",3,-1,9,9);
        plot("chilling","layers",4,0,1);
        plot("chilling","deep",1,0,1,78);
        plot("cultivation","sand",3,-2,12,12,12);
        plot("cultivation","end",2,-3,121,121,121,121);
        plot("desertification","sand",2,-3,3,3,3,2);
        plot("desertification","ice",2,0,1,79);
        plot("desertification","grass",1,0,2);
        plot("flatification","cut",3,0,1,3,1);
        plot("flatification","snow",1,0,1,78);
        plot("flatification","fill",3,-2,1);
        plot("irrigation","tree",1,0,17);
        plot("irrigation","sand",2,-2,12,12,12);
        plot("irrigation","fire",1,0,87,51);
        plot("mushroom","fungus",8,0,3);
        flush("terrain.tsv");
    }

    private void drinks() throws Exception {
        Object player=call(Class.forName("net.minecraftforge.common.util.FakePlayerFactory"),"getMinecraft",world);
        // EntityPlayerMP relays effect updates to its play handler. A local, unopened network manager
        // queues those packets without making a connection.
        Class<?> direction=Class.forName("net.minecraft.network.EnumPacketDirection");
        Class<?> manager=Class.forName("net.minecraft.network.NetworkManager");
        Object queue=manager.getConstructor(direction).newInstance(direction.getEnumConstants()[0]);
        Object server=call(call(Class.forName("net.minecraftforge.fml.common.FMLCommonHandler"),"instance"),
                "getMinecraftServerInstance");
        Class.forName("net.minecraft.network.NetHandlerPlayServer").getConstructor(
                Class.forName("net.minecraft.server.MinecraftServer"),manager,
                Class.forName("net.minecraft.entity.player.EntityPlayerMP")).newInstance(server,queue,player);
        Object food=call(player,"func_71024_bL");
        Object mug=call(Class.forName("ic2.core.ref.ItemName").getField("booze_mug").get(null),"getInstance");
        Constructor<?> make=Class.forName("net.minecraft.item.ItemStack").getConstructor(
                Class.forName("net.minecraft.item.Item"),int.class,int.class);
        rows.add("kind\tbody\talcohol\tprogress\tseed\tstep\tname\tfood\tsaturation\teffects");
        for (int[] test : new int[][]{{0,0,0},{1,2,1},{2,3,3},{3,5,4},{4,6,6},{5,3,3},{6,0,0,100},
                {6,0,0,99},{7},{8},{9}}) {
            int kind=test[0],body=kind>6?0:test[1],alcohol=kind>6?0:test[2],progress=kind==6?test[3]:0;
            boolean risky=kind==5 || kind==6 && progress<100;
            for (int seed=0;seed<(risky ? 16 : 1);seed++) {
                call(player,"func_70674_bp");
                field(food,"field_75127_a").setInt(food,0);
                field(food,"field_75125_b").setFloat(food,0f);
                ((Random)field(world,"field_73012_v").get(world)).setSeed(seed);
                int value=kind<6 ? 1 | (body<<7) | (alcohol<<10) | (kind<<13) : 2 | (progress<<7);
                for (int i=1;i<=(risky ? 1 : 8);i++) {
                    Object cup=kind>6 ? stack("mug",new String[]{"cold_coffee","dark_coffee","coffee"}[kind-7])
                            : make.newInstance(mug,1,value);
                    Object item=call(cup,"func_77973_b");
                    String name=kind>6 ? "-" : (String)call(item,"func_77653_i",cup);
                    Object empty=call(item,"func_77654_b",cup,world,player);
                    if (call(empty,"func_77973_b")!=call(stack("mug","empty"),"func_77973_b")
                            || !call(empty,"func_77952_i").equals(0)) throw new AssertionError("no empty cup");
                    List<String> effects=new ArrayList<>();
                    for (Object effect : (java.util.Collection<?>)call(player,"func_70651_bq")) {
                        Object type=call(effect,"func_188419_a");
                        effects.add(call(type,"getRegistryName")+"="+call(effect,"func_76458_c")+","+call(effect,"func_76459_b"));
                    }
                    java.util.Collections.sort(effects);
                    rows.add(kind+"\t"+body+"\t"+alcohol+"\t"+progress+"\t"+seed+"\t"+i+"\t"+name+"\t"
                            +field(food,"field_75127_a").getInt(food)+"\t"+field(food,"field_75125_b").getFloat(food)
                            +"\t"+String.join(";",effects));
                }
            }
        }
        flush("drinks.tsv");
    }

    @Mod.EventHandler public void started(FMLServerStartedEvent event) throws Exception {
        if (!Files.isRegularFile(Paths.get("crafting.scratch"))) throw new AssertionError("External world");
        world=call(Class.forName("net.minecraftforge.common.DimensionManager"),"getWorld",0);
        barrels();
        terrain();
        drinks();
        Files.createFile(Paths.get("crafting.pass"));
    }
}
