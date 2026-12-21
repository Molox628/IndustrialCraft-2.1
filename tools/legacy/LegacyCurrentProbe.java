package ic2.legacy;

import java.util.Random;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;

/** Test one update of a real IC2 fluid and record the current before the update. */
@Mod(modid="ic2_flow_probe", name="IC2 flow", version="1",
        dependencies="required-after:ic2", acceptableRemoteVersions="*", serverSideOnly=true)
public final class LegacyCurrentProbe {
    private static Object world;
    private final List<String> rows = new ArrayList<>();

    private static Object call(Object receiver, String name, Object... args) throws Exception {
        Class<?> type = receiver instanceof Class ? (Class<?>)receiver : receiver.getClass();
        for (Method method : type.getMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount() != args.length) continue;
            try { return method.invoke(receiver, args); }
            catch (IllegalArgumentException ignored) { }
        }
        throw new NoSuchMethodException(type.getName() + "." + name);
    }

    private static Object pos(int x, int y, int z) throws Exception {
        return Class.forName("net.minecraft.util.math.BlockPos")
                .getConstructor(int.class, int.class, int.class).newInstance(8+x, 160+y, 8+z);
    }

    private static Object block(String name) throws Exception {
        Object block = call(Class.forName("net.minecraft.block.Block"), "func_149684_b", name);
        if (block == null) throw new AssertionError(name);
        return block;
    }

    private static void place(Object p, Object b, int meta) throws Exception {
        call(world, "func_180501_a", p, call(b, "func_176203_a", meta), 0);
    }

    private static String value(Object p, Object base) throws Exception {
        Object state = call(world, "func_180495_p", p);
        Object block = call(state, "func_177230_c");
        return block == base ? String.valueOf(call(block, "func_176201_c", state))
                : block == block("minecraft:air") ? "." : "#";
    }

    private static double axis(Object vector, String name) throws Exception {
        return vector.getClass().getField(name).getDouble(vector);
    }

    private void sample(String row) throws Exception {
        String[] r = row.split("\t");
        Object fluid = block("ic2:" + r[1]);
        int dir = Integer.parseInt(r[2]);
        Object air = block("minecraft:air"), stone = block("minecraft:stone");
        // The same three square layers are reset before each direct call. No scheduled ticks run.
        for (int y=-1; y<=1; y++) for (int x=-5; x<=5; x++) for (int z=-5; z<=5; z++) {
            place(pos(x,y,z), y == dir ? stone : air, 0);
        }
        for (String cell : r[3].split(" ")) {
            String[] c = cell.split(",");
            Object p = pos(Integer.parseInt(c[0]), Integer.parseInt(c[1])*dir, Integer.parseInt(c[2]));
            if (Character.isDigit(c[3].charAt(0))) place(p, fluid, Integer.parseInt(c[3]));
            else place(p, block(c[3]), 0);
        }
        Object center = pos(0,0,0);
        Object vector = call(fluid, "getFlowVector", world, center);
        String xyz = String.format(Locale.ROOT, "%.10f\t%.10f\t%.10f",
                axis(vector,"field_72450_a"), axis(vector,"field_72448_b"), axis(vector,"field_72449_c"));
        boolean displaces = (Boolean)call(fluid, "canDisplace", world, pos(1,0,0));
        Object state = call(world, "func_180495_p", center);
        call(fluid, "func_180650_b", world, center, state, new Random(42));
        rows.add(r[0] + "\t" + r[1] + "\t" + xyz + "\t" + displaces + "\t"
                + value(center,fluid) + "\t" + value(pos(0,dir,0),fluid)
                + value(pos(1,0,0),fluid) + value(pos(-1,0,0),fluid)
                + value(pos(0,0,1),fluid) + value(pos(0,0,-1),fluid)
                + "\t" + call(call(call(world,"func_180495_p",pos(1,0,0)), "func_177230_c"),"getRegistryName"));
    }

    private static String name(Object pos) throws Exception {
        Object block=call(call(world,"func_180495_p",pos),"func_177230_c");
        return String.valueOf(call(block,"getRegistryName"));
    }

    private void lavaContacts() throws Exception {
        List<String> results=new ArrayList<>();
        results.add("fluid\tx\ty\tz\tlavaLevel\tlavaLast\tresult\tneighbor");
        Object origin=pos(0,0,0), empty=block("minecraft:air");
        for (int x=-2;x<=2;x++) for (int y=-2;y<=2;y++) for (int z=-2;z<=2;z++)
            place(pos(x,y,z),empty,0);
        for (String name : new String[]{"air","biogas","biomass","construction_foam","coolant",
                "distilled_water","hot_coolant","hot_water","pahoehoe_lava","steam","superheated_steam",
                "uu_matter","weed_ex","oxygen","hydrogen","heavy_water","creosote","milk"}) {
            Object fluid=block("ic2:"+name);
            for (int[] d : new int[][] {{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}}) {
                Object next=pos(d[0],d[1],d[2]);
                for (int depth : new int[] {0,1,4,5,8,15}) {
                    Object lava=block(depth==0 ? "minecraft:lava" : "minecraft:flowing_lava");
                    for (boolean last : new boolean[]{true,false}) {
                        place(origin,empty,0);
                        place(next,empty,0);
                        if (last) place(next,fluid,0);
                        else place(origin,lava,depth);
                        call(world,"func_180501_a",last ? origin : next,
                                call(last ? lava : fluid,"func_176203_a",last ? depth : 0),3);
                        results.add(name+"\t"+d[0]+"\t"+d[1]+"\t"+d[2]+"\t"+depth+"\t"+last+
                                "\t"+name(origin)+"\t"+name(next));
                    }
                }
                place(origin,empty,0);
                place(next,empty,0);
            }
        }
        Files.write(Paths.get("contacts.tsv"),results,StandardCharsets.UTF_8);
    }

    @Mod.EventHandler public void started(FMLServerStartedEvent event) throws Exception {
        if (!Files.isRegularFile(Paths.get("crafting.scratch"))) throw new AssertionError("External world");
        world = call(Class.forName("net.minecraftforge.common.DimensionManager"), "getWorld", 0);
        rows.add("case\tfluid\tdx\tdy\tdz\tdisplaceEast\tcenter\tverticalEWSN\teastBlock");
        for (String row : Files.readAllLines(Paths.get("cases.tsv"), StandardCharsets.UTF_8))
            if (!row.startsWith("case\t")) sample(row);
        Files.write(Paths.get("currents.tsv"), rows, StandardCharsets.UTF_8);
        lavaContacts();
        Files.createFile(Paths.get("crafting.pass"));
    }
}
