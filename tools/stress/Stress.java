package ic2stress;

import dev.architectury.event.events.common.CommandRegistrationEvent;
import dev.architectury.event.events.common.TickEvent;
import ic2.api.energy.EnergyNet;
import ic2.api.energy.EnergyPort;
import ic2.api.energy.IEnergyNetEventReceiver;
import ic2.api.energy.TeleporterStorage;
import ic2.port.EnergyNetwork;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Compiled only into a temporary test add-on. All fixture changes use normal server commands. */
final class Stress implements IEnergyNetEventReceiver {
    private static final int BASE = 1024, WIDTH = 32, LAYERS = 2, PER_LAYER = WIDTH / 2;
    private static final int SOURCE_EU = 280000, PACKET = 128;
    private static final int TOTAL = LAYERS * ((WIDTH - 2) * WIDTH + PER_LAYER + 1);
    private static final int CUT = TOTAL - LAYERS * WIDTH;

    private final Map<BlockPos, WeakReference<BlockEntity>> ports = new HashMap<>();
    private final Map<BlockPos, WeakReference<BlockEntity>> unloaded = new HashMap<>();
    private int adds, removes;
    private String error;
    private final long[] elapsed = new long[4096];
    private String window;
    private long started, time, firstTick;
    private int samples;

    static void install() {
        if (!Files.isRegularFile(Path.of("ic2-stress.scratch"))) return;
        var probe = new Stress();
        TickEvent.SERVER_PRE.register(server -> {
            if (probe.window != null) {
                probe.time = server.overworld().getGameTime();
                probe.started = System.nanoTime();
            }
        });
        TickEvent.SERVER_POST.register(server -> {
            probe.record(server.overworld());
            probe.follow(server.overworld().getGameTime());
        });
        CommandRegistrationEvent.EVENT.register((dispatcher, build, selection) -> {
            for (String stage : new String[]{"init", "cold", "live", "isolated", "absent", "reload",
                    "reconnect", "watch", "edge", "recover", "removed", "empty", "active", "resumed", "cleared", "finish"}) {
                dispatcher.register(Commands.literal("ic2_stress_" + stage).executes(ctx -> {
                    var source = ctx.getSource();
                    if (source.getEntity() != null || source.getLevel() != source.getServer().overworld()) return 0;
                    try {
                        String result = probe.checkpoint(source.getLevel(), stage);
                        source.sendSuccess(() -> Component.literal("IC2_STRESS_PASS " + stage + " " + result), false);
                        return 1;
                    } catch (Exception | AssertionError e) {
                        e.printStackTrace();
                        source.sendFailure(Component.literal("IC2_STRESS_FAIL " + stage + " " + e));
                        return 0;
                    }
                }));
            }
        });
    }

    @Override public void onAdd(EnergyPort port) {
        if (ports.putIfAbsent(port.pos(), new WeakReference<>(port.owner())) != null)
            error = "Duplicate registration " + port.pos();
        adds++;
    }

    @Override public void onRemove(EnergyPort port) {
        var old = ports.remove(port.pos());
        if (old == null || old.get() != port.owner()) error = "Stale removal " + port.pos();
        removes++;
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        Class<?> type = owner instanceof Class<?> c ? c : owner.getClass();
        var field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    // Looking up public ports alone would miss a cache retaining owners after the chunk vanished.
    // This white-box check deliberately depends on the implementation of this build.
    private static void registry(ServerLevel level, int count) throws ReflectiveOperationException {
        Map<?, ?> pending = (Map<?, ?>)((ThreadLocal<?>)field(EnergyNetwork.class, "PENDING")).get();
        require(!pending.containsKey(level), "Unexpected pending EU frame");
        Object dimension = dimension(level);
        if (dimension == null && count == 0) return;
        require(dimension != null, "Missing EU dimension");
        Object grid = field(dimension, "grid");
        Object routes = field(grid, "paths");
        size(dimension, "current", count);
        size(dimension, "external", 0);
        size(routes, "topology", count);
        size(grid, "fallback", 0);
        if (count == 0) {
            size(routes, "cached", 0);
            require((int)field(routes, "storedSteps") == 0, "Retained route steps");
        }
    }

    private static void size(Object owner, String name, int expected) throws ReflectiveOperationException {
        int size = ((Map<?, ?>)field(owner, name)).size();
        require(size == expected, name + "=" + size + ", expected " + expected);
    }

    private static void chunks(ServerLevel level, boolean expected) {
        for (int x = BASE; x < BASE + WIDTH; x += 16)
            for (int z = BASE; z < BASE + WIDTH; z += 16) {
                var chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                require((chunk != null) == expected, "Chunk " + x + "/" + z + " loaded=" + (chunk != null));
            }
    }

    private void nodes(ServerLevel level, int count) throws ReflectiveOperationException {
        require(error == null, error);
        require(adds - removes == count && ports.size() == count,
                "Registration count +" + adds + " -" + removes + ", expected " + count);
        registry(level, count);
        for (var port : ports.entrySet()) {
            var actual = EnergyNet.instance.getSubTile(level, port.getKey());
            require(actual != null && actual.owner() == port.getValue().get(), "Missing owner " + port.getKey());
        }
    }

    private void checkUnload(ServerLevel level) throws ReflectiveOperationException {
        chunks(level, false);
        nodes(level, 0);
        for (var port : unloaded.entrySet()) {
            var pos = port.getKey();
            var old = port.getValue().get();
            require(old == null || old.isRemoved(), "Owner still enabled at " + pos);
            require(EnergyNet.instance.getSubTile(level, pos) == null, "Orphan " + pos);
        }
        chunks(level, false);
    }

    private void checkReload(int count) {
        require(unloaded.size() == count, "Incomplete prior snapshot");
        for (var port : unloaded.entrySet()) {
            var fresh = ports.get(port.getKey());
            require(fresh != null && fresh.get() != null && fresh.get() != port.getValue().get(),
                    "Reused unloaded owner " + port.getKey());
        }
        unloaded.clear();
    }

    private static int stored(ServerLevel level, int x, int y, int z) {
        var pos = new BlockPos(BASE + x, y, BASE + z);
        require(level.getBlockEntity(pos) instanceof TeleporterStorage, "Missing store at " + pos);
        return ((TeleporterStorage)level.getBlockEntity(pos)).storedEu();
    }

    private int sentTicks;
    private long last;

    // Each of the 16 equally rated sources sends only east. The other CESUs cannot accept
    // from the mesh on that face. Thus there is precisely one reachable sink per plane.
    private String balance(ServerLevel level, long minTicks, long maxTicks) {
        int newTicks = -1, total = 0, received = 0;
        for (int layer = 0; layer < LAYERS; layer++) {
            int y = 160 + 2 * layer;
            int expected = 0;
            for (int z = 0; z < WIDTH; z += 2) {
                int debit = SOURCE_EU - stored(level, 0, y, z);
                require(debit >= 0 && debit % PACKET == 0, "Invalid source debit " + debit);
                int ticks = debit / PACKET;
                require(ticks >= sentTicks + minTicks && ticks <= sentTicks + maxTicks,
                        "Wrong packet count at " + y + "/" + z + ": " + ticks + " after " + sentTicks
                        + ", expected +" + minTicks + ".." + maxTicks);
                if (newTicks < 0) newTicks = ticks;
                require(ticks == newTicks, "Unequal source debits");
                int cables = WIDTH - 2 + Math.abs(z - WIDTH / 2);
                expected += ticks * (PACKET - cables / 5); // floor(0.2 EU per copper cable)
                total += debit;
            }
            int actual = stored(level, WIDTH - 1, y, WIDTH / 2);
            require(actual == expected, "MFSU at " + y + " stored " + actual + ", expected " + expected);
            received += actual;
        }
        sentTicks = newTicks;
        last = level.getGameTime();
        return "packets=" + newTicks * LAYERS * PER_LAYER + " debit=" + total + " received=" + received
                + " lost=" + (total - received);
    }

    private int radius;
    private int trackingTicks, stoppedTicks, partialTicks, movingTicks, moved;
    private boolean tracking;
    private final int[] ledger = new int[PER_LAYER * LAYERS];
    private long observed;

    // Use only registered, weakly held owners here. An observation must never load a chunk.
    private int reading(int x, int y, int z) {
        var key = new BlockPos(BASE + x, y, BASE + z);
        var owner = ports.get(key);
        if (owner == null) return -1;
        if (owner.get() instanceof TeleporterStorage storage) return storage.storedEu();
        throw new AssertionError("Missing active owner at " + key);
    }

    private void follow(long tick) {
        if (!tracking || tick == observed || error != null) return;
        try {
            require(tick == observed + 1, "Observation gap " + observed + " to " + tick);
            observed = tick;
            trackingTicks++;
            if (ports.isEmpty()) stoppedTicks++;
            else if (ports.size() < TOTAL) partialTicks++;
            else movingTicks++;
            for (int layer = 0; layer < LAYERS; layer++) {
                int y = 160 + 2 * layer;
                int received = reading(WIDTH - 1, y, WIDTH / 2), expected = 0;
                for (int i = 0; i < PER_LAYER; i++) {
                    int z = i * 2, slot = layer * PER_LAYER + i;
                    int source = reading(0, y, z);
                    if (source >= 0) {
                        int debit = SOURCE_EU - source - PACKET * ledger[slot];
                        require(debit == 0 || debit == PACKET, "Replayed or rolled back " + debit + " EU at " + tick);
                        require(received >= 0 || debit == 0, "Debit without MFSU at " + tick);
                        require(ports.size() != TOTAL || debit == PACKET, "Missing full-network debit at " + tick);
                        ledger[slot] += debit / PACKET;
                        moved += debit / PACKET;
                    }
                    expected += ledger[slot] * (PACKET - (WIDTH - 2 + Math.abs(z - WIDTH / 2)) / 5);
                }
                require(received < 0 || received == expected,
                        "Sink replay or loss " + received + "/" + expected + " at tick " + tick);
            }
        } catch (AssertionError failure) {
            error = failure.getMessage();
        }
    }

    private static Object dimension(ServerLevel level) throws ReflectiveOperationException {
        return ((Map<?, ?>)((ThreadLocal<?>)field(EnergyNetwork.class, "GRIDS")).get()).get(level);
    }

    private static long searches(ServerLevel level) throws ReflectiveOperationException {
        Object routes = field(field(dimension(level), "grid"), "paths");
        return (long)field(routes, "searches");
    }
    private long startSearches;
    private boolean activeTiming;

    private void record(ServerLevel level) {
        if (window == null || level.getGameTime() == time) return;
        if (samples == elapsed.length) {
            error = "Timing window overflow";
            return;
        }
        elapsed[samples++] = System.nanoTime() - started;
        if (activeTiming && samples == 1) {
            try {
                if ((long)field(dimension(level), "time") != level.getGameTime())
                    error = "Timing callback ran before EnergyNetwork.finishTick";
            } catch (ReflectiveOperationException failure) {
                error = failure.toString();
            }
        }
    }

    private String checkpoint(ServerLevel level, String stage) throws Exception {
        long now = level.getGameTime(), delta = now - last;
        String details = "";
        if (!stage.equals("absent")) chunks(level, true);
        switch (stage) {
            case "init" -> {
                nodes(level, 0);
                EnergyNet.instance.registerEventReceiver(this);
                while (radius < 8 && level.shouldTickBlocksAt(new BlockPos(BASE - 16 * (radius + 1), 160, BASE)))
                    radius++;
                require(radius < 8, "No finite ticket boundary");
                details = "anchor=" + (BASE - radius * 16);
            }
            case "cold" -> {
                nodes(level, TOTAL);
                details = balance(level, delta - 2, delta - 2);
            }
            case "live" -> {
                nodes(level, TOTAL);
                details = balance(level, delta, delta);
            }
            case "isolated" -> {
                nodes(level, CUT);
                details = balance(level, 0, 0);
                unloaded.putAll(ports);
            }
            case "absent" -> checkUnload(level);
            case "reload" -> {
                nodes(level, CUT);
                checkReload(CUT);
                details = balance(level, 0, 0);
            }
            case "reconnect" -> {
                nodes(level, TOTAL);
                details = balance(level, delta, delta);
            }
            case "watch" -> {
                nodes(level, TOTAL);
                details = balance(level, delta, delta);
                unloaded.putAll(ports);
                java.util.Arrays.fill(ledger, sentTicks);
                observed = now;
                tracking = true;
            }
            case "edge" -> {
                nodes(level, LAYERS * ((WIDTH / 2 - 1) * WIDTH + PER_LAYER));
                require(reading(0, 160, 0) >= 0 && reading(WIDTH - 1, 160, WIDTH / 2) == -1, "Bad edge");
            }
            case "recover" -> {
                tracking = false;
                nodes(level, TOTAL);
                checkReload(TOTAL);
                require(stoppedTicks > 0 && partialTicks > 0 && movingTicks > 0 && moved > 0,
                        "Missing simulation states");
                details = "tracked=" + trackingTicks + " halted=" + stoppedTicks + " partial=" + partialTicks
                        + " live=" + movingTicks + " packetsDuringTransition=" + moved;
            }
            case "removed" -> nodes(level, 0);
            case "finish" -> {
                require(window != null, "No open measurement");
                require(samples == now - firstTick && samples > 0,
                        "Measured " + samples + " server ticks in " + (now - firstTick) + " world ticks");
                boolean active = window.equals("active") || window.equals("resumed");
                nodes(level, active ? TOTAL : 0);
                if (active) {
                    details = balance(level, samples, samples);
                    long misses = searches(level) - startSearches;
                    require(misses == 0, "Searches in unchanged mesh " + misses);
                    details += " newSearches=" + misses;
                }
                var rows = new StringBuilder();
                for (int i = 0; i < samples; i++)
                    rows.append(window).append('\t').append(firstTick + i + 1).append('\t').append(elapsed[i]).append('\n');
                Files.writeString(Path.of("timings.tsv"), rows, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                details += " phase=" + window + " samples=" + samples;
                window = null;
                last = now;
                EnergyNet.instance.registerEventReceiver(this);
            }
            default -> {
                require(window == null, "Measurement already started");
                boolean active = stage.equals("active") || stage.equals("resumed");
                nodes(level, active ? TOTAL : 0);
                activeTiming = active;
                if (active) {
                    details = balance(level, delta, delta);
                    startSearches = searches(level);
                }
                // Exclude observation callbacks during the stable benchmark interval.
                EnergyNet.instance.unregisterEventReceiver(this);
                samples = 0;
                firstTick = now;
                time = now; // The console command may run between this tick's PRE and POST hooks.
                window = stage;
                last = now;
            }
        }
        return "tick=" + now + " nodes=" + ports.size() + " adds=" + adds + " removes=" + removes + " " + details;
    }
}
