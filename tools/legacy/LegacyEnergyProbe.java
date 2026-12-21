package ic2.legacy;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/** One actual 1.12.2 server tick against IC2's registered EU network, with synthetic test endpoints. */
@Mod(modid="ic2_legacy_energy", name="IC2 EU measurements", version="1",
        dependencies="required-after:ic2", acceptableRemoteVersions="*", serverSideOnly=true)
public final class LegacyEnergyProbe {
    private static Object level, network;
    private static Method add, stats;
    private static Class<?> location, position;
    private static boolean active;
    private static int tick;
    private final List<Line> lines = new ArrayList<>();

    private static Class<?> api(String name) throws ClassNotFoundException {
        return Class.forName("ic2.api.energy.tile." + name);
    }

    private static final class Line {
        final String definition;
        final int count, sourceTier, initial, packets, sinkTier, demand, limit;
        final Object cable, source, sink;
        double drawn, received;
        int calls, melted, stripped, overload = -1, inputTier = Integer.MIN_VALUE;
        String side = "none", input = "none", output = "none";
        final boolean forward;

        Line(int index, String definition) throws Exception {
            this.definition = definition;
            String[] spec = definition.split(" ");
            Class<?> type = Class.forName("ic2.core.block.wiring.CableType");
            Object material = type.getField(spec[1]).get(null);
            cable = Class.forName("ic2.core.block.wiring.TileEntityCable").getConstructor(type, int.class)
                    .newInstance(material, Integer.valueOf(spec[2]));
            count = Integer.parseInt(spec[3]);
            sourceTier = Integer.parseInt(spec[4]);
            initial = Integer.parseInt(spec[5]);
            packets = Integer.parseInt(spec[6]);
            sinkTier = Integer.parseInt(spec[7]);
            demand = Integer.parseInt(spec[8]);
            limit = Integer.parseInt(spec[9]);
            forward = Boolean.parseBoolean(spec[10]);
            int y = 70 + index * 5;
            source = port(1, y, api("IMultiEnergySource"));
            for (int x = 0; x < count; x++) port(x + 2, y, api("IEnergyConductor"));
            sink = port(count + 2, y, api("IEnergySink"), api("IOverloadHandler"));
        }

        private Object port(int x, int y, Class<?>... roles) throws Exception {
            int dx = x, dy = y, dz = 8;
            if (definition.startsWith("axis_")) {
                int delta = x - 1;
                dx = 8;
                switch (definition.split(" ")[0]) {
                    case "axis_down": dy -= delta; break;
                    case "axis_up": dy += delta; break;
                    case "axis_north": dz -= delta; break;
                    case "axis_south": dz += delta; break;
                    case "axis_west": dx -= delta; break;
                    case "axis_east": dx += delta; break;
                    default: throw new AssertionError(definition);
                }
            }
            final Object pos = position.getConstructor(int.class, int.class, int.class).newInstance(dx, dy, dz);
            Class<?>[] interfaces = new Class<?>[roles.length + 1];
            interfaces[0] = location;
            System.arraycopy(roles, 0, interfaces, 1, roles.length);
            InvocationHandler handler = (proxy, method, args) -> {
                switch (method.getName()) {
                    case "hashCode": return System.identityHashCode(proxy);
                    case "equals": return proxy == args[0];
                    case "toString": return "Probe " + pos;
                    case "getPosition": return pos;
                    case "getWorldObj": return level;
                    case "acceptsEnergyFrom":
                        if (x == count + 2) input = ((Enum<?>)args[1]).name();
                        return true;
                    case "emitsEnergyTo":
                        if (x == 1) output = ((Enum<?>)args[1]).name();
                        return x != 1 || forward;
                    case "getConductionLoss":
                    case "getInsulationEnergyAbsorption":
                    case "getInsulationBreakdownEnergy":
                    case "getConductorBreakdownEnergy": return method.invoke(cable);
                    case "removeConductor": melted++; return null;
                    case "removeInsulation": stripped++; return null;
                    case "getOfferedEnergy": return active ? initial - drawn : 0.0;
                    case "sendMultipleEnergyPackets": return packets > 1;
                    case "getMultipleEnergyPacketAmount": return packets;
                    case "getSourceTier": return sourceTier;
                    case "drawEnergy": drawn += (Double)args[0]; return null;
                    case "getSinkTier": return sinkTier;
                    case "getDemandedEnergy": return demand - received;
                    case "injectEnergy":
                        calls++;
                        side = ((Enum<?>)args[0]).name();
                        inputTier = ((Double)args[2]).intValue();
                        double amount = (Double)args[1];
                        double accepted = Math.min(amount, limit);
                        received += accepted;
                        return amount - accepted;
                    case "onOverload": overload = (Integer)args[0]; return true;
                    default: throw new UnsupportedOperationException(method.toString());
                }
            };
            Object result = Proxy.newProxyInstance(getClass().getClassLoader(), interfaces, handler);
            add.invoke(network, result);
            return result;
        }

        String row() throws Exception {
            Object input = stats.invoke(network, sink);
            Object output = stats.invoke(network, source);
            if (input == null || output == null) throw new AssertionError("Missing network endpoint " + definition);
            Class<?> type = input.getClass();
            return String.format(Locale.ROOT, "%s\t%.3f\t%.3f\t%d\t%s\t%s\t%d\t%d\t%d\t%.3f\t%.3f\t%.0f",
                    definition.replace(' ', '\t'), drawn, received, calls, side,
                    calls == 0 ? "none" : String.valueOf(inputTier), melted, stripped, overload,
                    type.getMethod("getEnergyIn").invoke(input), type.getMethod("getEnergyOut").invoke(output),
                    type.getMethod("getVoltage").invoke(input)) + "\t" + this.output + "\t" + this.input;
        }
    }

    @Mod.EventHandler
    public void started(FMLServerStartedEvent event) throws Exception {
        if (!Files.isRegularFile(Paths.get("crafting.scratch"))) throw new AssertionError("Temporary world only");
        level = Class.forName("net.minecraftforge.common.DimensionManager").getMethod("getWorld", int.class).invoke(null, 0);
        position = Class.forName("net.minecraft.util.math.BlockPos");
        Class.forName("net.minecraft.world.World").getMethod("func_175726_f", position).invoke(level,
                position.getConstructor(int.class, int.class, int.class).newInstance(8, 100, 8));
        location = Class.forName("ic2.api.info.ILocatable");
        network = Class.forName("ic2.api.energy.EnergyNet").getField("instance").get(null);
        add = network.getClass().getMethod("addTile", location);
        stats = network.getClass().getMethod("getNodeStats", api("IEnergyTile"));
        for (String fixture : new String[]{
                "direct copper 0 0 1 32 1 1 2000 2000 true",
                "small copper 1 1 1 1 1 1 2000 2000 true",
                "medium copper 1 1 1 32 1 1 2000 2000 true",
                "floor copper 1 4 1 32 1 1 2000 2000 true",
                "whole copper 1 5 1 32 1 1 2000 2000 true",
                "weak copper 1 5 1 1 1 1 2000 2000 true",
                "gold gold 2 3 2 128 1 2 2000 2000 true",
                "iron iron 3 5 3 512 1 3 2000 2000 true",
                "detector detector 0 2 1 32 1 1 2000 2000 true",
                "splitter splitter 0 3 1 32 1 1 2000 2000 true",
                "glass glass 0 10 5 8192 1 5 9000 9000 true",
                "limited copper 1 5 2 128 1 1 32 100 true",
                "partial iron 1 2 1 32 1 1 100 13 true",
                "refused iron 1 2 1 32 1 1 100 0 true",
                "closed copper 1 1 1 32 1 1 100 100 false",
                "idle copper 1 1 1 32 1 1 0 100 true",
                "tier_limit copper 1 1 1 128 1 1 1000 1000 true",
                "four_packets copper 1 1 1 128 4 1 1000 1000 true",
                "safe tin 1 1 2 33 1 2 1000 1000 true",
                "breakdown tin 1 1 2 34 1 1 1000 1000 true",
                "overload copper 1 1 2 128 1 1 1000 1000 true",
                "direct_overload copper 1 0 2 128 1 1 1000 1000 true",
                "shield iron 3 2 2 128 1 1 32 1000 true",
                "exposed tin 0 5 2 128 1 1 32 1000 true",
                "peak glass 0 3 5 16384 2 5 20000 20000 true",
                "axis_down copper 1 1 1 32 1 1 100 100 true",
                "axis_up copper 1 1 1 32 1 1 100 100 true",
                "axis_north copper 1 1 1 32 1 1 100 100 true",
                "axis_south copper 1 1 1 32 1 1 100 100 true",
                "axis_west copper 1 1 1 32 1 1 100 100 true",
                "axis_east copper 1 1 1 32 1 1 100 100 true"
        }) lines.add(new Line(lines.size(), fixture));
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent public void tick(TickEvent.ServerTickEvent event) throws Exception {
        if (event.phase == TickEvent.Phase.START) {
            active = ++tick == 6;
        } else if (active) {
            active = false;
            List<String> rows = new ArrayList<>();
            rows.add("name\tcable\tlayers\tlength\tsourceTier\toffer\tpackets\tsinkTier\tdemand\tlimit\tforward"
                    + "\tdrawn\treceived\tcalls\tface\tinputTier\tmelted\tstripped\toverload\tmeterIn\tmeterOut\tvoltage\temitsTo\tacceptsFrom");
            for (Line line : lines) rows.add(line.row());
            if (lines.get(0).drawn != 32 || lines.get(0).received < 31) throw new AssertionError("No pulse " + rows.get(1));
            Files.write(Paths.get("energy.tsv"), rows, StandardCharsets.UTF_8);
            Files.createFile(Paths.get("crafting.pass"));
        }
    }
}
