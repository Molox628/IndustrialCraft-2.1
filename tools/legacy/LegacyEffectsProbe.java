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

/** Read the server-side IC2 2.8.222 generator policy, including the real updateEntityServer
 * transitions. The test performs no writes to an existing world or to the original JAR. */
@Mod(modid="ic2_effects_probe",name="IC2 generator phases",version="1",
        dependencies="required-after:ic2", acceptableRemoteVersions="*", serverSideOnly=true)
public final class LegacyEffectsProbe {
    private final List<String> rows = new ArrayList<>();
    private Object world, pos;

    private static Field field(Object value,String name) throws Exception {
        for (Class<?> type=value.getClass(); type!=null; type=type.getSuperclass()) {
            try {
                Field result=type.getDeclaredField(name);
                result.setAccessible(true);
                return result;
            } catch (NoSuchFieldException ignored) {}
        }
        throw new NoSuchFieldException(name);
    }

    private static Method method(Object value,String name) throws Exception {
        for (Class<?> type=value.getClass(); type!=null; type=type.getSuperclass()) {
            try {
                Method result=type.getDeclaredMethod(name);
                result.setAccessible(true);
                return result;
            } catch (NoSuchMethodException ignored) {}
        }
        throw new NoSuchMethodException(name);
    }

    private Object create(String suffix) throws Exception {
        Object value=Class.forName("ic2.core.block."+suffix).newInstance();
        value.getClass().getMethod("func_145834_a",Class.forName("net.minecraft.world.World")).invoke(value,world);
        value.getClass().getMethod("func_174878_a",pos.getClass()).invoke(value,pos);
        return value;
    }

    private void record(String id,String type,int phase,boolean initial,int working) throws Exception {
        boolean lamp=id.equals("luminator_flat");
        Object machine=create(lamp ? "wiring.TileEntityLuminator" : "generator.tileentity.TileEntity"+type);
        Field active=field(machine,"active");
        Method light=method(machine,"getLightValue");
        active.setBoolean(machine,false);
        int off=(Integer)light.invoke(machine);
        active.setBoolean(machine,true);
        int on=(Integer)light.invoke(machine);
        active.setBoolean(machine,initial);
        boolean delayed=!lamp && (Boolean)method(machine,"delayActiveUpdate").invoke(machine);
        Object sound=lamp ? null : method(machine,"getOperationSoundFile").invoke(machine);
        List<String> transitions=new ArrayList<>();
        if (phase>=0) {
            Field fuel=field(machine,"fuel");
            Field ticker=field(machine,"ticker");
            Method update=method(machine,"updateEntityServer");
            field(machine,"ticksSinceLastActiveUpdate").setInt(machine,phase);
            boolean previous=initial;
            for (int tick=0; tick<770; tick++) {
                // Three windows of varying duty cycles, controlled by the normal watermill input.
                boolean supplied=tick<256 ? tick<working : tick<512 ? tick-256>=working : tick<768;
                fuel.setInt(machine,supplied?1:0);
                ticker.setInt(machine,0); // No ambient water is sampled in the dry fixture.
                update.invoke(machine);
                boolean next=active.getBoolean(machine);
                if (next!=previous) transitions.add(Integer.toString(tick));
                previous=next;
            }
        }
        rows.add(id+"\t"+delayed+"\t"+off+"\t"+on+"\t"+(sound==null?"-":sound)+"\t"+phase+"\t"+
                initial+"\t"+working+"\t"+(transitions.isEmpty()?"-":String.join(",",transitions)));
    }

    @Mod.EventHandler public void started(FMLServerStartedEvent event) throws Exception {
        if (!Files.isRegularFile(Paths.get("crafting.scratch"))) throw new AssertionError("External world");
        world=Class.forName("net.minecraftforge.common.DimensionManager").getMethod("getWorld",int.class).invoke(null,0);
        pos=Class.forName("net.minecraft.util.math.BlockPos").getConstructor(int.class,int.class,int.class)
                .newInstance(8,180,8);
        rows.add("id\tdelayed\toff\ton\tloop\tphase\tinitial\tworking\ttransitions");
        record("generator","Generator",-1,false,0);
        record("geo_generator","GeoGenerator",-1,false,0);
        record("wind_generator","WindGenerator",-1,false,0);
        record("rt_generator","RTGenerator",-1,false,0);
        record("solar_generator","SolarGenerator",-1,false,0);
        record("luminator_flat","Luminator",-1,false,0);
        for (int phase:new int[]{0,1,127,255}) for (boolean initial:new boolean[]{false,true})
            for (int working:new int[]{0,127,128,129,256}) record("water_generator","WaterGenerator",phase,initial,working);
        Files.write(Paths.get("effects.tsv"),rows,StandardCharsets.UTF_8);
        Files.createFile(Paths.get("crafting.pass"));
    }
}
