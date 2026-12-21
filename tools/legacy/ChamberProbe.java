package ic2.legacy;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;

/** Execute IC2's actual two-pass chamber processor. No fuel, heat or transfer formula is implemented here. */
@Mod(modid="ic2_chamber_probe", name="IC2 chamber observations", version="1", dependencies="required-after:ic2",
        acceptableRemoteVersions="*", serverSideOnly=true)
public final class ChamberProbe {
    private static final String U="uranium_fuel_rod", Q="quad_uranium_fuel_rod", M="mox_fuel_rod";
    private final List<String> rows=new ArrayList<String>();

    private static Object call(Object receiver,String name,Object... args) throws Exception {
        Class<?> type=receiver instanceof Class ? (Class<?>) receiver : receiver.getClass();
        for(Method method:type.getMethods()) {
            if(!method.getName().equals(name) || method.getParameterCount()!=args.length) continue;
            try { return method.invoke(receiver,args); }
            catch(IllegalArgumentException ignored) { }
        }
        throw new NoSuchMethodException(type.getName()+"."+name);
    }

    private static Field field(Object receiver,String name) throws Exception {
        for(Class<?> type=receiver.getClass(); type!=null; type=type.getSuperclass()) {
            try {
                Field f=type.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch(NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(name);
    }

    private String describe(Object stack) throws Exception {
        if(stack==null || (Boolean)call(stack,"func_190926_b")) return "-";
        Object item=call(stack,"func_77973_b");
        String name=call(item,"getRegistryName").toString().replace("ic2:","");
        if(name.equals("nuclear")) name=call(item,"getType",stack).toString();
        try { return name+"@"+call(item,"getCustomDamage",stack); }
        catch(NoSuchMethodException notDamageable) { return name+"@0"; }
    }

    private void measure(String name,int start,boolean fluid,int end,String... parts) throws Exception {
        Object core=Class.forName("ic2.core.block.reactor.tileentity.TileEntityNuclearReactorElectric")
                .getConstructor().newInstance();
        Object redstone=field(core,"redstone").get(core);
        field(redstone,"redstoneInput").setInt(redstone,15);
        field(core,"fluidCooled").setBoolean(core,fluid);
        call(core,"setHeat",start);
        for(int i=0;i<parts.length;i++) {
            if(parts[i].equals("-")) continue;
            String[] part=parts[i].split("@");
            Object stack=call(Class.forName("ic2.api.item.IC2Items"),"getItem",part[0],null);
            if(stack==null) throw new AssertionError("Missing "+parts[i]);
            if(part.length>1) call(call(stack,"func_77973_b"),"setCustomDamage",stack,Integer.parseInt(part[1]));
            call(core,"setItemAt",i%3,i/3,stack);
        }
        Field output=field(core,"output"), max=field(core,"maxHeat"), effect=field(core,"hem");
        Field emitted=field(core,"EmitHeatbuffer"), heat=field(core,"heat");
        Method step=core.getClass().getMethod("processChambers");
        double total=0;
        long dissipated=0;
        for(int n=1;n<=end;n++) {
            // Reset the per-cycle fields as updateEntityServer does. Fluid cases use an unlimited heat sink.
            output.setFloat(core,0); max.setInt(core,10000); effect.setFloat(core,1); emitted.setInt(core,0);
            step.invoke(core);
            total+=output.getFloat(core);
            dissipated+=emitted.getInt(core);
            if(n>5 && n<end-2 && n%1000!=0) continue;
            List<String> now=new ArrayList<String>();
            for(int i=0;i<parts.length;i++) now.add(describe(call(core,"getItemAt",i%3,i/3)));
            rows.add(name+"\t"+start+"\t"+fluid+"\t"+String.join(",",parts)+"\t"+n+"\t"
                    +output.getFloat(core)+"\t"+heat.getInt(core)+"\t"+max.getInt(core)+"\t"
                    +effect.getFloat(core)+"\t"+emitted.getInt(core)+"\t"+total+"\t"+dissipated+"\t"+String.join(",",now));
        }
    }

    @Mod.EventHandler
    public void started(FMLServerStartedEvent event) throws Exception {
        if(!Files.isRegularFile(Paths.get("crafting.scratch"))) throw new AssertionError("External world");
        rows.add("case\tstart\tfluid\tparts\tcycle\toutput\theat\tmax\theatEffect\temitted\tsumOutput\tsumEmitted\tresult");
        measure("uraniumLife",0,false,20001,U,"heat_vent");
        measure("moxLife",4800,true,10001,M,"heat_vent");
        for(String prefix:new String[]{"","dual_","quad_"}) {
            measure(prefix+"uranium",0,false,4,prefix+U+"@19997","advanced_heat_vent");
            measure(prefix+"mox",7600,true,4,prefix+M+"@9997","advanced_heat_vent");
        }
        for(int h:new int[]{0,2999,3000,4999,5000,5001,5999,6000,8999,9000}) {
            measure("breeding"+h,h,true,5,M,"lithium_fuel_rod","dual_uranium_fuel_rod");
            measure("threshold"+h,h,true,5,M,"lithium_fuel_rod@9998","dual_uranium_fuel_rod");
        }
        for(int h:new int[]{4999,5000,5001,6000,9000}) {
            measure("moxBoundary"+h,h,true,4,M,"heat_storage");
        }
        measure("ventHull",1200,true,5,"reactor_heat_vent@998");
        measure("ventExternal",1200,true,5,Q,"overclocked_heat_vent@999");
        measure("reflector",500,false,5,Q,"neutron_reflector@29995","dual_uranium_fuel_rod");
        measure("thick",200,true,5,Q,"thick_neutron_reflector@119998",M);
        measure("iridium",4900,false,5,M,"iridium_reflector",Q);
        measure("plateBefore",5500,true,5,"heat_plating",M,"heat_storage","containment_plating","plating");
        measure("plateAfter",5500,true,5,M,"heat_storage","heat_plating","containment_plating","plating");
        measure("red",500,true,5,Q,"rsh_condensator@19997",M);
        measure("lapis",500,false,5,M,"lzh_condensator@99980",U);
        measure("ventBreak",8000,true,5,U,"overclocked_heat_vent@978",Q);
        measure("cellBreak",90,true,5,U,"heat_storage@9998",M,"tri_heat_storage@29990","component_heat_vent","hex_heat_storage@59999");
        measure("spread",4781,false,25,Q,"advanced_heat_exchanger@521","overclocked_heat_vent@342",
                "heat_exchanger@196","component_heat_exchanger@3445","reactor_heat_exchanger@191",
                "hex_heat_storage@13451","reactor_heat_vent@388","tri_heat_storage@4807");
        measure("cross",40,true,25,"rsh_condensator@10510","component_heat_vent","heat_storage@4999",
                "component_heat_exchanger@240","heat_exchanger@120","advanced_heat_exchanger@30",
                "lzh_condensator@22310","reactor_heat_exchanger","reactor_heat_vent");
        measure("collapse",9100,false,6,"heat_storage@9997",Q,"heat_storage@9998",
                "uranium_fuel_rod@19999","quad_mox_fuel_rod@9999","dual_uranium_fuel_rod@19999");
        Files.write(Paths.get("chambers.tsv"),rows,StandardCharsets.UTF_8);
        Files.createFile(Paths.get("crafting.pass"));
    }
}
