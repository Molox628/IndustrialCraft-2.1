package ic2test.world;

import dev.architectury.event.events.common.CommandRegistrationEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.state.BlockState;

/** Installed only in a disposable server. Observe generated terrain before any interaction. */
public final class WorldProbe {
    private static final String[] NAMES = {"copper_ore","tin_ore","lead_ore","uranium_ore",
            "iron_ore","coal_ore","redstone_ore","rubber_wood","wet","trees","stone","open_ground","water_surface"};
    private final Map<BlockState,Integer> cache = new IdentityHashMap<>();
    private final List<String> rows = new ArrayList<>();
    private final List<BlockPos> wet = new ArrayList<>();
    private final List<BlockPos> roots = new ArrayList<>();

    static void register() {
        ChestProbe.register();
        CommandRegistrationEvent.EVENT.register((dispatcher,build,selection) ->
            dispatcher.register(Commands.literal("ic2_measure_world").executes(context -> {
                try {
                    int radius = Integer.parseInt(Files.readString(Path.of("world.scratch")).trim());
                    if (radius < 1 || radius > 12) throw new AssertionError(radius);
                    if (Files.exists(Path.of("ore.scratch"))) {
                        if (!OreProbe.verify(context.getSource().getLevel())) return 0;
                    } else new WorldProbe().measure(context.getSource().getLevel(), radius);
                    context.getSource().sendSuccess(() -> Component.literal("IC2_WORLD_PASS"),false);
                    return 1;
                } catch (Exception | AssertionError e) {
                    e.printStackTrace();
                    context.getSource().sendFailure(Component.literal("IC2_WORLD_FAIL " + e));
                    return 0;
                }
            })));
    }
    private static int kind(BlockState state) {
        if (state.isAir()) return -2;
        var key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (key.getNamespace().equals("ic2")) {
            if (key.getPath().equals("rubber_wood")) return state.toString().contains("resin=2") ? 8 : 7;
            for (int i=1; i<=3; i++) if (key.getPath().equals(NAMES[i])) return i;
        }
        if (!key.getNamespace().equals("minecraft")) return -1;
        return switch (key.getPath()) {
            case "copper_ore","deepslate_copper_ore" -> 0;
            case "iron_ore","deepslate_iron_ore" -> 4;
            case "coal_ore","deepslate_coal_ore" -> 5;
            case "redstone_ore","deepslate_redstone_ore" -> 6;
            case "grass_block","dirt","podzol","coarse_dirt","rooted_dirt" -> -3;
            case "water" -> -4;
            case "stone","granite","andesite","diorite" -> 10;
            default -> -1;
        };
    }
    private void row(String prefix, int[] counts) {
        StringBuilder out = new StringBuilder(prefix);
        for (int count : counts) out.append('\t').append(count);
        rows.add(out.toString());
    }
    private void measure(ServerLevel level, int radius) throws IOException {
        rows.add("type\tx\tz\tbiome\t" + String.join("\t", NAMES));
        boolean late=Files.exists(Path.of("late.scratch"));
        if (late && Files.isRegularFile(Path.of("ingredients.scratch"))) IngredientProbe.verify(level);
        var progression=late ? new LateGame(level,radius) : Files.exists(Path.of("supplies.scratch")) ? new NaturalProgression(level) : null;
        var names=new IdentityHashMap<BlockState,String>();
        boolean compare=Files.exists(Path.of("migration.scratch"));
        var stored=new ArrayList<String>();
        int[][] heights = new int[level.getHeight()][NAMES.length];
        int offset=Files.exists(Path.of("offset.txt")) ? Integer.parseInt(Files.readString(Path.of("offset.txt"))) : 0;
        for (int x=offset-radius; x<=offset+radius; x++) for (int z=-radius; z<=radius; z++) {
            var chunk = level.getChunk(x,z);
            var center = new BlockPos(x*16+8, level.getSeaLevel(), z*16+8);
            var biome = level.getBiome(center).unwrapKey().orElseThrow().identifier();
            var layers = chunk.getSections();
            int[] counts = new int[NAMES.length];
            int[] tops=new int[256];
            int[] topHeight=new int[256];
            boolean[] below = new boolean[256];
            for (int sy=0; sy<layers.length; sy++) {
                var layer=layers[sy];
                if (layer.hasOnlyAir()) { java.util.Arrays.fill(below,false); continue; }
                for (int h=0; h<16; h++) for (int i=0; i<256; i++) {
                    var state=layer.getBlockState(i&15,h,i>>>4);
                    int k=cache.computeIfAbsent(state,WorldProbe::kind);
                    int y=sy*16+h;
                    if (progression!=null && k!=-2) {
                        if (!names.containsKey(state)) names.put(state,late ? LateGame.resource(state) : NaturalProgression.sample(state));
                        var name=names.get(state);
                        if (name!=null) progression.observe(name,16*x+(i&15),level.getMinY()+y,16*z+(i>>>4));
                    }
                    if (compare && (k>=0 && k<=3 || k==7 || k==8)) {
                        stored.add((16*x+(i&15))+"\t"+(level.getMinY()+y)+"\t"+(16*z+(i>>>4))+"\t"+state);
                    }
                    if (k!=-2) { tops[i]=k; topHeight[i]=y; }
                    if (k>=0) { counts[k]++; heights[y][k]++; }
                    if (k==8) {
                        counts[7]++; heights[y][7]++;
                        wet.add(new BlockPos(16*x+(i&15),level.getMinY()+y,16*z+(i>>>4)));
                    }
                    boolean trunk=k==7 || k==8;
                    if (trunk && !below[i]) {
                        counts[9]++;
                        heights[y][9]++;
                        roots.add(new BlockPos(16*x+(i&15),level.getMinY()+y,16*z+(i>>>4)));
                    }
                    below[i]=trunk;
                }
            }
            for (int i=0; i<256; i++) {
                int surface=tops[i]==-3 ? 11 : tops[i]==-4 ? 12 : -1;
                if (surface>0) { counts[surface]++; heights[topHeight[i]][surface]++; }
            }
            row("chunk\t"+x+"\t"+z+"\t"+biome,counts);
        }
        for (int i=0; i<heights.length; i++) row("height\t"+(level.getMinY()+i)+"\t0\t-",heights[i]);
        Files.write(Path.of("world.tsv"),rows);
        if (compare) Files.write(Path.of("stored.tsv"),stored);
        if (Files.exists(Path.of("mixed.scratch"))) mixed(level);
        if (progression!=null) progression.run(wet);
    }
    private void mixed(ServerLevel level) throws IOException {
        var swamps=TagKey.create(Registries.BIOME,Identifier.parse("ic2:rubber_swamps"));
        var forest=TagKey.create(Registries.BIOME,Identifier.parse("ic2:rubber_forests"));
        var map=new ArrayList<String>();
        map.add("x\ty\tz\tcenter\tswamp_mask\tforest_mask");
        int border=0;
        for (var root:roots) {
            // The original decorator selects trees in the 16x16 square starting at (+8,+8).
            var center=new BlockPos(((root.getX()-8)>>4)*16+8,level.getSeaLevel(),((root.getZ()-8)>>4)*16+8);
            int swampMask=0,forestMask=0;
            for (int i=0;i<4;i++) {
                var biome=level.getBiome(center.offset((i&1)*15,0,(i>>1)*15));
                if (biome.is(swamps)) swampMask |= 1<<i;
                if (biome.is(forest)) forestMask |= 1<<i;
            }
            if ((swampMask|forestMask)==0) throw new AssertionError("No eligible corner at "+center);
            if (((swampMask|forestMask)&1)==0) border++;
            map.add(root.getX()+"\t"+root.getY()+"\t"+root.getZ()+"\t"
                    +level.getBiome(center).unwrapKey().orElseThrow().identifier()+"\t"+swampMask+"\t"+forestMask);
        }
        if (border==0) throw new AssertionError("No grove with non-forest center");
        Files.write(Path.of("mixed.tsv"),map);
    }
}
