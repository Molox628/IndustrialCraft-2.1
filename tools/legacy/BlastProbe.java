package ic2.legacy;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;

/** A data recorder on the 1.12.2 server. No explosion implementation is included here. */
@Mod(modid="ic2_blast_probe",name="IC2 terrain measurements",version="1",dependencies="required-after:ic2",
        acceptableRemoteVersions="*",serverSideOnly=true)
public final class BlastProbe {
    private static final int R=6;
    private static int block(String kind,int x,int y,int z) {
        if (x==0 && y==0 && z==0) return 0;
        if ("stone".equals(kind)) return 1;
        if ("soil".equals(kind)) return 3;
        if ("wet".equals(kind) && x==1) return 9;
        if ("obsidian".equals(kind) && x==1) return 49;
        if ("lava".equals(kind) && x==1) return 11;
        if ("shield".equals(kind) && (x==1 || z==-1 && x<0)) return 7;
        int distance=Math.max(Math.max(Math.abs(x),Math.abs(y)),Math.abs(z));
        if(distance<=1) return 0;
        if(distance==2) return (x+2*y+z)%3==0 ? 5 : 0;
        if(distance==3) return (x+y+z)%2==0 ? 1 : 3;
        return distance==5 ? 3 : 0;
    }

    @Mod.EventHandler
    public void started(FMLServerStartedEvent event) throws Exception {
        if(!Files.isRegularFile(Paths.get("crafting.scratch"))) throw new AssertionError("External world");
        Object level=Class.forName("net.minecraftforge.common.DimensionManager").getMethod("getWorld",int.class).invoke(null,0);
        Class<?> pos=Class.forName("net.minecraft.util.math.BlockPos");
        Class<?> state=Class.forName("net.minecraft.block.state.IBlockState");
        Class<?> block=Class.forName("net.minecraft.block.Block");
        Class<?> world=Class.forName("net.minecraft.world.World");
        Class<?> type=Class.forName("ic2.core.ExplosionIC2$Type");
        Class<?> blast=Class.forName("ic2.core.ExplosionIC2");
        Constructor<?> create=blast.getConstructor(world,Class.forName("net.minecraft.entity.Entity"),
                double.class,double.class,double.class,float.class,float.class,type);
        Method set=world.getMethod("func_180501_a",pos,state,int.class);
        Method air=world.getMethod("func_175623_d",pos);
        Object[] states=new Object[50];
        for(int id:new int[]{0,1,3,5,7,9,11,49}) {
            Object b=block.getMethod("func_149729_e",int.class).invoke(null,id);
            states[id]=block.getMethod("func_176223_P").invoke(b);
        }
        List<String> out=new ArrayList<>();
        out.add("fixture\ttype\tpower\tcenter\tblocks\tremovedXYZ");
        for(String test:new String[]{"soil Normal 5.5","stone Normal 5.5","layers Normal 5","layers Normal 10",
                "shield Nuclear 10","wet Normal 10","wet Electrical 10","wet Nuclear 10","layers Heat 10",
                "soil Heat 1","shield Electrical 2.5","soil Nuclear 15","obsidian Normal 14","obsidian Nuclear 18",
                "lava Normal 10","lava Nuclear 10"}) {
            String[] f=test.split(" ");
            double offset=test.equals("layers Normal 10") ? .125 : .5;
            List<Object> grid=new ArrayList<>();
            List<String> coords=new ArrayList<>();
            Constructor<?> position=pos.getConstructor(int.class,int.class,int.class);
            for(int y=-R;y<=R;y++) for(int z=-R;z<=R;z++) for(int x=-R;x<=R;x++) {
                Object p=position.newInstance(8+x,160+y,8+z);
                int id=block(f[0],x,y,z);
                set.invoke(level,p,states[id],2);
                if(id!=0) { grid.add(p); coords.add(x+","+y+","+z); }
            }
            Object effect=create.newInstance(level,null,8+offset,160+offset,8+offset,Float.valueOf(f[2]),0f,type.getField(f[1]).get(null));
            if ("wet".equals(f[0]) || "obsidian".equals(f[0]) || "lava".equals(f[0])) {
                Method resistance=block.getMethod("getExplosionResistance",world,pos,
                        Class.forName("net.minecraft.entity.Entity"),Class.forName("net.minecraft.world.Explosion"));
                java.util.Map<String,Integer> seen=new java.util.TreeMap<>();
                for (Object p:grid) {
                    Object current=world.getMethod("func_180495_p",pos).invoke(level,p);
                    Object b=state.getMethod("func_177230_c").invoke(current);
                    String name=b.getClass().getMethod("getRegistryName").invoke(b).toString();
                    String key=name+" resistance="+resistance.invoke(b,level,p,null,effect);
                    seen.put(key,seen.getOrDefault(key,0)+1);
                }
                System.out.println("IC2_MATERIALS "+test+" "+seen);
            }
            blast.getMethod("doExplosion").invoke(effect);
            List<String> removed=new ArrayList<>();
            for(int i=0;i<grid.size();i++) if((Boolean)air.invoke(level,grid.get(i))) removed.add(coords.get(i));
            out.add(String.join("\t",f)+"\t"+offset+"\t"+removed.size()+"\t"+String.join("|",removed));
        }
        Files.write(Paths.get("blasts.tsv"),out,StandardCharsets.UTF_8);
        List<String> strengths=new ArrayList<>();
        strengths.add("family\tname\thardness\tresistance");
        for(String name:new String[]{"ic2.core.ref.TeBlock","ic2.core.block.type.ResourceBlock"}) {
            Class<?> family=Class.forName(name);
            for(Object value:family.getEnumConstants()) {
                strengths.add(family.getSimpleName()+"\t"+family.getMethod("getName").invoke(value)+"\t"
                        +family.getMethod("getHardness").invoke(value)+"\t"+family.getMethod("getExplosionResistance").invoke(value));
            }
        }
        Files.write(Paths.get("strengths.tsv"),strengths,StandardCharsets.UTF_8);
        Files.createFile(Paths.get("crafting.pass"));
    }
}
