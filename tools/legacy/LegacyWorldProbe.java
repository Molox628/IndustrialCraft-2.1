package ic2.legacy;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;

/** Read the generated blocks of a fresh Forge world without calling any IC2 generation method. */
@Mod(modid="ic2_world_probe", name="IC2 terrain observations", version="1", dependencies="required-after:ic2",
        acceptableRemoteVersions="*", serverSideOnly=true)
public final class LegacyWorldProbe {
    private static final String[] NAMES = {"copper_ore","tin_ore","lead_ore","uranium_ore",
            "iron_ore","coal_ore","redstone_ore","rubber_wood","wet","trees","stone","open_ground","water_surface"};
    private final Map<Object, Integer> cache = new IdentityHashMap<>();
    private final List<String> rows = new ArrayList<>();

    private int kind(Object state) {
        Integer prior = cache.get(state);
        if (prior != null) return prior;
        String id = state.toString();
        int value = -1;
        if (id.equals("minecraft:air")) value=-2;
        if (id.startsWith("minecraft:grass[") || id.startsWith("minecraft:dirt[")) value=-3;
        if (id.startsWith("minecraft:water[") || id.startsWith("minecraft:flowing_water[")) value=-4;
        if (id.startsWith("ic2:resource")) {
            for (int i = 0; i < 4; i++) if (id.contains(NAMES[i])) value = i;
        } else if (id.startsWith("ic2:rubber_wood")) value = id.contains("wet_") ? 8 : 7;
        else if (id.startsWith("minecraft:stone[")) value = 10;
        else for (int i = 4; i <= 6; i++) if (id.equals("minecraft:" + NAMES[i])) value = i;
        cache.put(state, value);
        return value;
    }

    private void row(String prefix, int[] counts) {
        StringBuilder out = new StringBuilder(prefix);
        for (int count : counts) out.append('\t').append(count);
        rows.add(out.toString());
    }

    @Mod.EventHandler public void started(FMLServerStartedEvent event) throws Exception {
        if (!Files.isRegularFile(Paths.get("crafting.scratch"))) throw new AssertionError("External world");
        int radius = Integer.parseInt(Files.readAllLines(Paths.get("radius.txt")).get(0));
        Object world = Class.forName("net.minecraftforge.common.DimensionManager").getMethod("getWorld", int.class).invoke(null, 0);
        Class<?> level = Class.forName("net.minecraft.world.World");
        Class<?> pos = Class.forName("net.minecraft.util.math.BlockPos");
        Class<?> chunk = Class.forName("net.minecraft.world.chunk.Chunk");
        Class<?> section = Class.forName("net.minecraft.world.chunk.storage.ExtendedBlockStorage");
        Method cell = section.getMethod("func_177485_a", int.class, int.class, int.class);
        Method terrain = chunk.getMethod("func_177419_t");
        Method sections = chunk.getMethod("func_76587_i");
        Method load = level.getMethod("func_72964_e", int.class, int.class);
        Method biome = level.getMethod("func_180494_b", pos);
        int sea = (Integer)level.getMethod("func_181545_F").invoke(world);
        System.out.println("IC2_SEA_LEVEL " + sea);
        rows.add("type\tx\tz\tbiome\t" + String.join("\t", NAMES));
        // Include the extra positive edges needed by the 1.12.2 populate pass.
        for (int x = -radius-1; x <= radius+1; x++)
            for (int z = -radius-1; z <= radius+1; z++) load.invoke(world, x, z);
        int[][] heights = new int[256][NAMES.length];
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            Object ch = load.invoke(world, x, z);
            if (!(Boolean)terrain.invoke(ch)) throw new AssertionError("Unpopulated " + x + ":" + z);
            Object center = pos.getConstructor(int.class,int.class,int.class).newInstance(16*x+8, sea, 16*z+8);
            Object region = biome.invoke(world, center);
            Object name = region.getClass().getMethod("getRegistryName").invoke(region);
            Object[] layers = (Object[])sections.invoke(ch);
            int[] counts = new int[NAMES.length];
            int[] tops=new int[256];
            int[] topHeight=new int[256];
            boolean[] below = new boolean[256];
            for (int sy = 0; sy < layers.length; sy++) {
                Object layer = layers[sy];
                if (layer == null) { java.util.Arrays.fill(below, false); continue; }
                for (int h = 0; h < 16; h++) for (int i = 0; i < 256; i++) {
                    int k = kind(cell.invoke(layer, i & 15, h, i >>> 4));
                    int y = sy * 16 + h;
                    if (k!=-2) { tops[i]=k; topHeight[i]=y; }
                    if (k >= 0) { counts[k]++; heights[y][k]++; }
                    if (k == 8) { counts[7]++; heights[y][7]++; }
                    boolean trunk = k == 7 || k == 8;
                    if (trunk && !below[i]) { counts[9]++; heights[y][9]++; }
                    below[i] = trunk;
                }
            }
            for (int i=0; i<256; i++) {
                int surface=tops[i]==-3 ? 11 : tops[i]==-4 ? 12 : -1;
                if (surface>0) { counts[surface]++; heights[topHeight[i]][surface]++; }
            }
            row("chunk\t" + x + "\t" + z + "\t" + name, counts);
        }
        for (int y = 0; y < heights.length; y++) row("height\t" + y + "\t0\t-", heights[y]);
        Files.write(Paths.get("world.tsv"), rows, StandardCharsets.UTF_8);
        Files.createFile(Paths.get("crafting.pass"));
    }
}
