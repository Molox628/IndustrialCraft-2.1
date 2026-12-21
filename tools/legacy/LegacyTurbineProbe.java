package ic2.legacy;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/** Drive real rotors and EU consumers. Place all the blocks before the first server tick. */
@Mod(modid="ic2_turbine_probe", name="IC2 steam start", version="1",
        dependencies="required-after:ic2", acceptableRemoteVersions="*", serverSideOnly=true)
public final class LegacyTurbineProbe {
    private static Object world;
    private int tick;
    private final List<String> rows = new ArrayList<>();
    private final List<Line> lines = new ArrayList<>();

    private static Object call(Object receiver, String name, Object... args) throws Exception {
        Class<?> type = receiver instanceof Class ? (Class<?>)receiver : receiver.getClass();
        for (Method method : type.getMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount() != args.length) continue;
            try { return method.invoke(receiver, args); }
            catch (IllegalArgumentException ignored) { }
        }
        throw new NoSuchMethodException(type.getName() + "." + name);
    }

    private static Field field(Object instance, String name) throws NoSuchFieldException {
        for (Class<?> type = instance.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(name);
    }

    private static Object place(String type, int x, int y, int side) throws Exception {
        Object tile = Class.forName("ic2.core.block." + type).newInstance();
        field(tile, "facing").setByte(tile, (byte)side);
        Object pos = Class.forName("net.minecraft.util.math.BlockPos")
                .getConstructor(int.class, int.class, int.class).newInstance(x, y, 8);
        call(world, "func_180501_a", pos, call(tile, "getBlockState"), 0);
        call(world, "func_175690_a", pos, tile);
        if (call(world, "func_175625_s", pos) != tile) throw new AssertionError("Missing " + type);
        return tile;
    }

    private static final class Line {
        final Object turbine, generator, mfsu, steam, distilled;
        final String fluid;
        final int delay, dose, duration;
        final boolean reverse;

        Line(int y, String fluid, int delay, int dose, boolean reverse, int duration, boolean connected) throws Exception {
            this.fluid = fluid;
            this.delay = delay;
            this.dose = dose;
            this.duration = duration;
            this.reverse = reverse;
            String kin = "generator.tileentity.TileEntityKineticGenerator";
            Object first = reverse ? place(kin, 6, y, 4) : null;
            turbine = place("kineticgenerator.tileentity.TileEntitySteamKineticGenerator", 5, y, 5);
            generator = reverse ? first : place(kin, 6, y, 4);
            mfsu = connected ? place("wiring.TileEntityElectricMFSU", 7, y, 5) : null;
            place("machine.tileentity.TileEntityCondenser", 4, y, 4);
            steam = field(turbine, "steamTank").get(turbine);
            distilled = field(turbine, "distilledWaterTank").get(turbine);
            Object rotor = call(Class.forName("ic2.api.item.IC2Items"), "getItem", "crafting", "steam_turbine");
            call(turbine.getClass().getField("turbineSlot").get(turbine), "put", rotor);
        }

        int supply(int tick) throws Exception {
            int n = tick - delay;
            if (n < 1 || n > duration) return 0;
            Object stack = call(Class.forName("net.minecraftforge.fluids.FluidRegistry"), "getFluidStack", "ic2" + fluid, dose);
            int filled = (Integer)call(steam, "fillInternal", stack, true);
            if (filled != dose) throw new AssertionError("Refused steam " + filled);
            return filled;
        }

        String state(int tick, int offered) throws Exception {
            Object energy = mfsu == null ? null : field(mfsu, "energy").get(mfsu);
            return fluid + "\t" + dose + "\t" + delay + "\t" + reverse + "\t" + duration + "\t" + (mfsu != null)
                    + "\t" + tick + "\t" + offered
                    + "\t" + call(steam, "getFluidAmount") + "\t" + call(distilled, "getFluidAmount")
                    + "\t" + call(turbine, "getKUoutput") + "\t" + (energy == null ? 0.0 : call(energy, "getEnergy"))
                    + "\t" + field(generator,"production").get(generator);
        }
        int offered;
    }

    @Mod.EventHandler public void started(FMLServerStartedEvent event) throws Exception {
        if (!Files.isRegularFile(Paths.get("crafting.scratch"))) throw new AssertionError("External world");
        world = call(Class.forName("net.minecraftforge.common.DimensionManager"), "getWorld", 0);
        int y = 78;
        for (String fluid : new String[]{"superheated_steam", "steam"})
            for (int dose : new int[]{300, 1000})
                for (int delay : new int[]{0, 4})
                    for (boolean reverse : new boolean[]{false, true})
                        lines.add(new Line(y += 5, fluid, delay, dose, reverse, 20, true));
        for (boolean connected : new boolean[]{false, true})
            for (int delay : new int[]{0, 1, 2, 4})
                for (boolean reverse : new boolean[]{false, true})
                    lines.add(new Line(y += 5, "superheated_steam", delay, 2000, reverse, 1, connected));
        rows.add("fluid\tdose\tdelay\treverse\tduration\tconnected\ttick\toffered\tsteam\twater\tku\tmfsu\tproduction");
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent public void tick(TickEvent.ServerTickEvent event) throws Exception {
        if (tick > 27) return;
        if (event.phase == TickEvent.Phase.START) {
            tick++;
            for (Line line : lines) line.offered = line.supply(tick);
        } else {
            for (Line line : lines) rows.add(line.state(tick, line.offered));
            if (tick == 27) {
                Files.write(Paths.get("turbines.tsv"), rows, StandardCharsets.UTF_8);
                Files.createFile(Paths.get("crafting.pass"));
            }
        }
    }
}
