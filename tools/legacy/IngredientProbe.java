package ic2.legacy;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;

/** An observation-only Forge test mod. Compile against the universal Forge JAR without MCP mappings. */
@Mod(modid = "ic2_crafting_probe", name = "IC2 crafting ingredient probe", version = "1",
        dependencies = "required-after:ic2", acceptableRemoteVersions = "*", serverSideOnly = true)
public final class IngredientProbe {
    private static Object read(Object receiver, String name) throws Exception {
        Class<?> type = receiver instanceof Class<?> ? (Class<?>)receiver : receiver.getClass();
        while (type != null) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(receiver);
            } catch (NoSuchFieldException missing) {
                type = type.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static Object call(Object receiver, String name, Object... args) throws Exception {
        for (Method m : receiver.getClass().getMethods()) {
            if (!name.equals(m.getName()) || m.getParameterCount() != args.length) continue;
            m.setAccessible(true);
            try {
                return m.invoke(receiver, args);
            } catch (IllegalArgumentException overload) {
                // An unrelated overload has the same number of parameters.
            }
        }
        throw new NoSuchMethodException(receiver.getClass().getName() + "." + name);
    }

    private static Object sampleItem(String id, int metadata) throws Exception {
        Class<?> itemClass = Class.forName("net.minecraft.item.Item");
        Object item = itemClass.getMethod("func_111206_d", String.class).invoke(null, id);
        if (item == null) throw new AssertionError("Missing sample item " + id);
        return Class.forName("net.minecraft.item.ItemStack").getConstructor(itemClass, int.class, int.class)
                .newInstance(item, 1, metadata);
    }

    private final Set<String> samples = new java.util.TreeSet<>();

    private void check(int id,int slot,Object input,String family,String original,int meta,
                       String current,int damage) throws Exception {
        Object subject=sampleItem(original,meta);
        if (family.equals("wet_cell")) {
            Class<?> tag=Class.forName("net.minecraft.nbt.NBTTagCompound");
            Object root=tag.newInstance(), fluid=tag.newInstance();
            call(fluid,"func_74778_a","FluidName","water");
            call(fluid,"func_74768_a","Amount",1000);
            call(root,"func_74782_a","Fluid",fluid);
            call(subject,"func_77982_d",root);
        }
        boolean accepted=(Boolean)call(input,"matches",subject);
        samples.add("ic2:"+id+"\t"+slot+"\t"+family+"\t"+original+"@"+meta+"\t"+current+"\t"+damage+"\t"+accepted);
    }

    private void variants(int id,int slot,Object input,String old,String... names) throws Exception {
        for (int i=0;i<names.length;i++)
            check(id,slot,input,"wildcard",old,i,"minecraft:"+names[i],0);
    }

    private void inspect(int id,int slot,Object input) throws Exception {
        String kind=input.getClass().getSimpleName();
        if (kind.equals("RecipeInputOreDict")) {
            switch ((String)read(input,"input")) {
                case "treeLeaves": check(id,slot,input,"ore","ic2:leaves",0,"ic2:rubber_leaves",0); break;
                case "treeSapling": check(id,slot,input,"ore","ic2:sapling",0,"ic2:rubber_sapling",0); break;
                case "gemDiamond": check(id,slot,input,"ore","ic2:crafting",19,"ic2:industrial_diamond",0); break;
                case "craftingToolForgeHammer":
                    check(id,slot,input,"catalyst","ic2:forge_hammer",1,"ic2:forge_hammer",1); break;
                case "craftingToolWireCutter":
                    check(id,slot,input,"catalyst","ic2:cutter",1,"ic2:cutter",1); break;
            }
        }
        if (!kind.equals("RecipeInputItemStack")) return;
        Object stack=read(input,"input");
        String key=call(call(stack,"func_77973_b"),"getRegistryName").toString();
        int metadata=(Integer)call(stack,"func_77960_j");
        if (metadata==32767) {
            switch (key) {
                case "minecraft:stone":
                    variants(id,slot,input,key,"stone","granite","polished_granite","diorite",
                            "polished_diorite","andesite","polished_andesite"); break;
                case "minecraft:dirt": variants(id,slot,input,key,"dirt","coarse_dirt","podzol"); break;
                case "minecraft:sand": variants(id,slot,input,key,"sand","red_sand"); break;
                case "minecraft:tallgrass": variants(id,slot,input,key,"dead_bush","short_grass","fern"); break;
                case "minecraft:wool":
                    variants(id,slot,input,key,"white_wool","orange_wool","magenta_wool","light_blue_wool",
                            "yellow_wool","lime_wool","pink_wool","gray_wool","light_gray_wool","cyan_wool",
                            "purple_wool","blue_wool","brown_wool","green_wool","red_wool","black_wool"); break;
            }
        } else if (metadata==0) {
            switch (key) {
                case "ic2:treetap": case "ic2:wrench": case "ic2:wrench_new": case "minecraft:shears":
                case "ic2:forge_hammer": case "ic2:cutter": case "ic2:rubber_boots": case "ic2:hazmat_helmet":
                    check(id,slot,input,"worn",key,1,key,1); break;
                case "ic2:fluid_cell": check(id,slot,input,"wet_cell",key,0,"ic2:water_cell",0); break;
            }
        }
    }

    // Register only in this disposable JVM, after recording unmodified behavior.
    private void observeOres(Object registry) throws Exception {
        java.util.Map<String,Object> slots=new java.util.HashMap<>();
        for (Object name:(Set<?>)call(registry,"getKeys")) {
            String key=name.toString();
            if (!key.matches("ic2:[0-9]+")) continue;
            Object recipe=call(registry,"getValue",name);
            if (!recipe.getClass().getSimpleName().startsWith("Adv")) continue;
            Object[] input=(Object[])read(recipe,"input");
            for (int i=0;i<input.length;i++) slots.put(key+"/"+i,input[i]);
        }
        List<String> lines=Files.readAllLines(Paths.get("ore-proxies.tsv"),StandardCharsets.UTF_8);
        java.util.Map<String,Object> proxies=new java.util.TreeMap<>();
        for (String line:lines) {
            String[] row=line.split("\t");
            Object subject=sampleItem(row[3],Integer.parseInt(row[4]));
            boolean accepted=(Boolean)call(slots.get(row[0]+"/"+row[1]),"matches",subject);
            if (row[3].equals("minecraft:planks")) {
                if (!accepted) throw new AssertionError("Missing planks: "+line);
                continue;
            }
            if (accepted)
                throw new AssertionError("Already registered: "+line);
            proxies.put(row[2],subject);
        }
        Class<?> ores=Class.forName("net.minecraftforge.oredict.OreDictionary");
        Method register=ores.getMethod("registerOre",String.class,Class.forName("net.minecraft.item.ItemStack"));
        for (java.util.Map.Entry<String,Object> item:proxies.entrySet())
            register.invoke(null,item.getKey(),item.getValue());
        List<String> result=new ArrayList<>();
        result.add("key\tordinal\tore\toriginal\tmeta\titem\taccepted");
        for (String line:lines) {
            String[] row=line.split("\t");
            Object input=slots.get(row[0]+"/"+row[1]);
            boolean matched=(Boolean)call(input,"matches",sampleItem(row[3],Integer.parseInt(row[4])));
            result.add(line.substring(0,line.lastIndexOf('\t')+1)+matched);
        }
        Files.write(Paths.get("ore-inputs.tsv"),result,StandardCharsets.UTF_8);
    }

    private static void write(Object host, String name, Object value) throws Exception {
        Field field=host.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(host,value);
    }

    // Isolated TE with a preselected pattern and a real tank. Keep it active
    // to avoid sending network events from an entity not attached to a chunk.
    private void replicator() throws Exception {
        Class<?> type=Class.forName("ic2.core.block.machine.tileentity.TileEntityReplicator");
        Object single=read(Class.forName(type.getName()+"$Mode"),"SINGLE");
        Method update=type.getDeclaredMethod("updateEntityServer");
        Method rates=type.getDeclaredMethod("setOverclockRates");
        update.setAccessible(true);
        rates.setAccessible(true);
        Field active=Class.forName("ic2.core.block.TileEntityBlock").getDeclaredField("active");
        active.setAccessible(true);
        Object index=read(Class.forName("ic2.core.uu.UuIndex"),"instance");
        Object fluid=call(read(Class.forName("ic2.core.ref.FluidName"),"uu_matter"),"getInstance");
        List<String> rows=new ArrayList<>();
        rows.add("overclockers\tcopy\tticks\tmB\textraUuStored");
        for (int speed:new int[]{0,1,2,4}) {
            Object tile=type.newInstance();
            active.setBoolean(tile,true);
            Object tank=read(tile,"fluidTank");
            Object output=read(tile,"outputSlot");
            Object energy=read(tile,"energy");
            Object stack=Class.forName("net.minecraftforge.fluids.FluidStack")
                    .getConstructor(Class.forName("net.minecraftforge.fluids.Fluid"),int.class).newInstance(fluid,1000);
            call(tank,"setFluid",stack);
            if (speed>0) {
                Object modules=sampleItem("ic2:upgrade",0);
                call(modules,"func_190920_e",speed);
                call(read(tile,"upgradeSlot"),"put",modules);
            }
            rates.invoke(tile);
            Object ore=sampleItem("ic2:misc_resource",1);
            double price=(Double)call(index,"getInBuckets",ore);
            if (price!=12000*1.0e-5) throw new AssertionError("Iridium price "+price);
            for (int copy=1;copy<=2;copy++) {
                call(energy,"addEnergy",2000000.0);
                write(tile,"pattern",ore);
                write(tile,"patternUu",price);
                write(tile,"mode",single);
                int before=(Integer)call(tank,"getFluidAmount");
                int ticks=0;
                while ((Boolean)call(output,"isEmpty")) {
                    if (++ticks>1500) throw new AssertionError("Stalled replicator");
                    update.invoke(tile);
                }
                int used=before-(Integer)call(tank,"getFluidAmount");
                rows.add(speed+"\t"+copy+"\t"+ticks+"\t"+used+"\t"+read(tile,"extraUuStored"));
                call(output,"clear");
            }
        }
        Files.write(Paths.get("replicator.tsv"),rows,StandardCharsets.UTF_8);
    }

    @Mod.EventHandler
    public void started(FMLServerStartedEvent event) throws Exception {
        if (!Files.isRegularFile(Paths.get("crafting.scratch"))) throw new IllegalStateException("Missing server marker");
        Object registry=read(Class.forName("net.minecraftforge.fml.common.registry.ForgeRegistries"),"RECIPES");
        for (Object name:(Set<?>)call(registry,"getKeys")) {
            String key=name.toString();
            if (!key.matches("ic2:[0-9]+")) continue;
            Object recipe=call(registry,"getValue",name);
            String type=recipe.getClass().getSimpleName();
            if (!type.equals("AdvRecipe") && !type.equals("AdvShapelessRecipe") && !type.equals("ColourCarryingRecipe")) continue;
            Object[] entries=(Object[])read(recipe,"input");
            for (int i=0;i<entries.length;i++) inspect(Integer.parseInt(key.substring(4)),i,entries[i]);
        }
        List<String> rows=new ArrayList<>();
        rows.add("key\tordinal\tfamily\toriginal\titem\tdamage\taccepted");
        rows.addAll(samples);
        Files.write(Paths.get("ingredients.tsv"),rows,StandardCharsets.UTF_8);
        replicator();
        observeOres(registry);
        Files.createFile(Paths.get("crafting.pass"));
    }
}
