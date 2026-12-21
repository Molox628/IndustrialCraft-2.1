package ic2.port;

import ic2.api.energy.EnergyLoss;
import ic2.api.energy.EnergyNode;
import ic2.api.energy.EnergyPort;
import ic2.api.energy.EnergySides;
import ic2.api.energy.IEnergyNet;
import ic2.api.energy.IEnergyNetEventReceiver;
import ic2.api.energy.NodeStats;
import ic2.api.energy.Side;
import ic2.api.energy.tile.IColoredEnergyTile;
import ic2.api.energy.tile.IExplosionPowerOverride;
import ic2.api.energy.tile.IOverloadHandler;
import ic2.port.config.ExperimentalConfig;
import ic2.port.energy.Cable;
import ic2.port.energy.EnergizedItem;
import ic2.port.energy.EnergyGrid;
import ic2.port.energy.EnergyGrid.Point;
import ic2.port.energy.Paint;
import ic2.port.energy.WireEntity;
import ic2.port.explosion.Explosions;
import ic2.port.generation.GeneratorEntity;
import ic2.port.logic.Machine;
import java.util.*;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.Consumer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;

/** Collect ticking entities only. Distribution never searches chunks for connectivity. */
public final class EnergyNetwork implements IEnergyNet {
    public static final IEnergyNet INSTANCE = new EnergyNetwork();

    private record Entry(BlockEntity owner, EnergyNode endpoint, boolean managed, EnergySides restrictions) {
        Entry(BlockEntity owner, EnergyNode endpoint) { this(owner, endpoint, false, null); }
        IColoredEnergyTile paint() {
            if (restrictions instanceof IColoredEnergyTile local) return local;
            if (owner instanceof IColoredEnergyTile physical) return physical;
            return endpoint instanceof IColoredEnergyTile main ? main : null;
        }
    }
    private static final Side[] SIDES = Side.values();
    private static final String LOSS_KEY = "ic2LossMilli";

    public static void saveLoss(ValueOutput output, EnergyLoss loss) {
        if (loss.milliEu() != 0) output.putInt(LOSS_KEY, loss.milliEu());
    }

    public static void loadLoss(ValueInput input, EnergyLoss loss) {
        loss.restore(input.getIntOr(LOSS_KEY, 0));
    }

    private static final ThreadLocal<Map<ServerLevel, Map<Point, Entry>>> PENDING =
            ThreadLocal.withInitial(HashMap::new);
    private static final class Dimension {
        final EnergyGrid grid = new EnergyGrid();
        final Map<Point, Entry> external = new LinkedHashMap<>();
        Map<Point, Entry> current = Map.of();
        EnergyGrid.Report report;
        long time = Long.MIN_VALUE;
    }

    private static final ThreadLocal<Map<ServerLevel, Dimension>> GRIDS =
            ThreadLocal.withInitial(IdentityHashMap::new);
    private static final Set<IEnergyNetEventReceiver> LISTENERS = new CopyOnWriteArraySet<>();

    private record MeterRequest(Point point, Consumer<EnergyGrid.Measurement> receiver) {}
    private static final ThreadLocal<Map<ServerLevel, Map<Player, MeterRequest>>> METERS =
            ThreadLocal.withInitial(HashMap::new);

    private static Point point(BlockPos pos) { return new Point(pos.getX(), pos.getY(), pos.getZ()); }

    private static void checkThread(ServerLevel level) {
        if (!level.getServer().isSameThread()) throw new IllegalStateException("EU network requires the server thread");
    }

    private static boolean present(ServerLevel level, BlockEntity tile) {
        if (tile.isRemoved() || tile.getLevel() != level) return false;
        var pos = tile.getBlockPos();
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk != null && chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK) == tile;
    }

    @Override public boolean addTile(BlockEntity tile, EnergyNode node, EnergySides restrictions) {
        Objects.requireNonNull(node);
        if (!(tile.getLevel() instanceof ServerLevel level)) return false;
        checkThread(level);
        if (!present(level, tile) || node instanceof BlockEntity main && !present(level, main)) return false;
        Dimension state = GRIDS.get().computeIfAbsent(level, ignored -> new Dimension());
        Point pos = point(tile.getBlockPos());
        var previous = state.external.get(pos);
        if (previous != null && previous.owner == tile)
            return previous.endpoint == node && previous.restrictions == restrictions;
        Entry current = state.current.get(pos);
        if (current != null && current.owner == tile && !current.managed) return false;
        state.external.put(pos, new Entry(tile, node, true, restrictions));
        return true;
    }

    @Override public boolean removeTile(BlockEntity tile) {
        if (!(tile.getLevel() instanceof ServerLevel level)) return false;
        checkThread(level);
        Dimension state = GRIDS.get().get(level);
        if (state == null) return false;
        Point pos = point(tile.getBlockPos());
        Entry entry = state.external.get(pos);
        if (entry == null || entry.owner != tile || !state.external.remove(pos, entry)) return false;
        syncWires(level, state.current, pos, null);
        return true;
    }

    @Override public EnergyPort getSubTile(ServerLevel level, BlockPos pos) {
        checkThread(level);
        Dimension state = GRIDS.get().get(level);
        Entry entry = state == null ? null : state.current.get(point(pos));
        if (entry == null || entry.managed && state.external.get(point(pos)) != entry
                || !present(level, entry.owner)
                || entry.endpoint instanceof BlockEntity main && !present(level, main)
                || level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) return null;
        if (!entry.owner.getBlockPos().equals(pos) && level.getBlockState(pos).isAir()) return null;
        return new EnergyPort(level, pos.immutable(), entry.owner, entry.endpoint);
    }

    @Override public NodeStats getNodeStats(ServerLevel level, BlockPos pos) {
        return getSubTile(level, pos) == null ? null : GRIDS.get().get(level).report.stats(point(pos));
    }

    @Override public void registerEventReceiver(IEnergyNetEventReceiver receiver) {
        LISTENERS.add(Objects.requireNonNull(receiver));
    }

    @Override public void unregisterEventReceiver(IEnergyNetEventReceiver receiver) {
        LISTENERS.remove(receiver);
    }

    private static void notifyChanges(ServerLevel level, Map<Point, Entry> entries,
                                      Map<Point, Entry> other, boolean added) {
        if (LISTENERS.isEmpty()) return;
        entries.forEach((position, entry) -> {
            Entry old = other.get(position);
            if (old != null && old.owner == entry.owner && old.managed == entry.managed
                    && (!entry.managed || old.endpoint == entry.endpoint)) return;
            var port = new EnergyPort(level, block(position), entry.owner, entry.endpoint);
            for (var receiver : LISTENERS) {
                if (added) receiver.onAdd(port);
                else receiver.onRemove(port);
            }
        });
    }

    public static void unload(ServerLevel level) {
        PENDING.get().remove(level);
        METERS.get().remove(level);
        var state = GRIDS.get().remove(level);
        if (state != null) notifyChanges(level, state.current, Map.of(), false);
    }

    public static void stopped(MinecraftServer server) {
        for (var level : List.copyOf(GRIDS.get().keySet())) if (level.getServer() == server) unload(level);
        PENDING.remove();
        METERS.remove();
        GRIDS.remove();
    }

    /** One pending reading per player, delivered after this tick's transfers. A missing endpoint reports null. */
    public static void measure(ServerLevel level, Player viewer, BlockPos pos, Consumer<EnergyGrid.Measurement> receiver) {
        if (viewer.level() != level) return;
        PENDING.get().computeIfAbsent(level, k -> new LinkedHashMap<>());
        METERS.get().computeIfAbsent(level, k -> new IdentityHashMap<>()).put(viewer,
                new MeterRequest(new Point(pos.getX(), pos.getY(), pos.getZ()), receiver));
    }

    /** Visual connections follow the actual endpoint face, regardless of the current EU balance. */
    public static boolean connects(BlockEntity owner, Direction face, Paint color) {
        Side side = Side.valueOf(face.name());
        if (owner.getLevel() instanceof ServerLevel level) {
            var state = GRIDS.get().get(level);
            var port = state == null ? null : state.external.get(point(owner.getBlockPos()));
            if (port != null && port.owner == owner) {
                if (!matches(port.paint(), face, color)) return false;
                var local = port.restrictions;
                var endpoint = port.endpoint;
                return endpoint.sinkTier() >= 0 && endpoint.acceptsFrom(side)
                        && (local == null || local.acceptsFrom(side))
                        || endpoint.sourceTier() >= 0 && endpoint.emitsTo(side)
                        && (local == null || local.emitsTo(side));
            }
        }
        EnergyNode node;
        if (owner instanceof MachineEntity tile && tile.machine.capacity() > 0) node = new MachinePort(tile);
        else if (owner instanceof EnergyNode endpoint) node = endpoint;
        else return false;
        if (node instanceof IColoredEnergyTile painted && !matches(painted, face, color)) return false;
        return node.sinkTier() >= 0 && node.acceptsFrom(side) || node.sourceTier() >= 0 && node.emitsTo(side);
    }

    private static boolean matches(IColoredEnergyTile painted, Direction face, Paint color) {
        if (painted == null || color == Paint.BLACK) return true;
        var dye = painted.getColor(face);
        return dye == null || dye.name().equals(color.name());
    }

    private static void syncWires(ServerLevel level, Map<Point, Entry> ports, Point pos, Entry external) {
        for (Side side : SIDES) {
            Entry neighbor = ports.get(pos.relative(side));
            if (neighbor == null || !(neighbor.owner instanceof WireEntity wire) || wire.isRemoved()) continue;
            Direction face = Direction.valueOf(side.name());
            wire.syncPort(level, face.getOpposite(), external != null
                    && connects(external.owner, face, wire.cable().color()));
        }
    }

    private static Map<Point, EnergyGrid.Access> restrictions(Dimension state, Map<Point, EnergyNode> nodes) {
        if (state.external.isEmpty()) return Map.of();
        var result = new HashMap<Point, EnergyGrid.Access>();
        state.external.forEach((pos, entry) -> {
            if (nodes.get(pos) != entry.endpoint) return;
            var color = entry.paint();
            var local = entry.restrictions;
            if (color == null && local == null) return;
            int inputs = 0, outputs = 0;
            for (var side : SIDES) {
                if (color != null && nodes.get(pos.relative(side))
                        instanceof Cable cable && !matches(color, Direction.valueOf(side.name()), cable.color()))
                    continue;
                if (local == null || local.acceptsFrom(side)) inputs |= 1 << side.ordinal();
                if (local == null || local.emitsTo(side)) outputs |= 1 << side.ordinal();
            }
            result.put(pos, new EnergyGrid.Access(inputs, outputs));
        });
        return result;
    }

    /** External producers and consumers call this once at the end of their server tick. */
    public static void enqueue(Level level, BlockPos pos, BlockEntity entity) {
        if (entity instanceof EnergyNode endpoint) {
            enqueue(level, pos, entity, endpoint);
        } else if (entity instanceof MachineEntity machine) {
            if (machine.machine.capacity() == 0) return;
            MachinePort adapter = new MachinePort(machine);
            adapter.devices();
            enqueue(level, pos, entity, adapter);
        } else throw new IllegalArgumentException("Not an EU endpoint " + entity);
    }

    /** Several physical ports may nominate the same endpoint, e.g. reactor chambers. */
    public static void enqueue(Level level, BlockPos pos, BlockEntity entity, EnergyNode endpoint) {
        if (!(level instanceof ServerLevel serverLevel) || entity.isRemoved()) return;
        PENDING.get().computeIfAbsent(serverLevel, k -> new LinkedHashMap<>())
                .put(new Point(pos.getX(), pos.getY(), pos.getZ()), new Entry(entity, endpoint));
    }

    public static void finishTick(MinecraftServer server) {
        var pending = PENDING.get();
        // Server-post also fires under /tick freeze. Neither permanent registrations
        // nor a meter request should start distribution on a paused world.
        if (!server.tickRateManager().runsNormally() && pending.values().stream().allMatch(Map::isEmpty)) return;
        for (var world : GRIDS.get().entrySet()) {
            ServerLevel level = world.getKey();
            Dimension state = world.getValue();
            if (level.getServer() != server || level.getGameTime() == state.time) continue;
            // Include an empty frame when the last ticking port disappears. Explicit
            // addTile registrations do not need a block-entity ticker of their own.
            var ports = pending.computeIfAbsent(level, ignored -> new LinkedHashMap<>());
            state.external.entrySet().removeIf(item -> {
                Entry port = item.getValue();
                if (!present(level, port.owner) || port.endpoint instanceof BlockEntity main && !present(level, main))
                    return true;
                if (level.shouldTickBlocksAt(port.owner.getBlockPos())) ports.putIfAbsent(item.getKey(), port);
                return false;
            });
        }
        try {
            for (var entry : pending.entrySet()) {
                ServerLevel level = entry.getKey();
                if (level.getServer() != server) continue;
                Map<Point, EnergyNode> nodes = new LinkedHashMap<>();
                entry.getValue().entrySet().removeIf(item -> {
                    Point point = item.getKey();
                    Entry port = item.getValue();
                    if (!port.owner.isRemoved() && port.owner.getLevel() == level
                            && (!(port.endpoint instanceof BlockEntity tile) || !tile.isRemoved())
                            && level.getChunkSource().getChunkNow(point.x() >> 4, point.z() >> 4) != null) {
                        // A wire can be repainted after its own tick, before distribution.
                        if (port.owner instanceof WireEntity wire && !wire.cable().equals(port.endpoint)) {
                            port = new Entry(port.owner, wire.cable());
                            item.setValue(port);
                        }
                        if (port.endpoint instanceof GeneratorEntity generator) generator.prepareTurbine();
                        nodes.put(point, port.endpoint);
                        return false;
                    }
                    return true;
                });
                Dimension state = GRIDS.get().computeIfAbsent(level, ignored -> new Dimension());
                state.time = level.getGameTime();
                state.external.forEach((pos, port) -> {
                    if (entry.getValue().get(pos) == port) syncWires(level, entry.getValue(), pos, port);
                });
                var meters = METERS.get().remove(level);
                Set<Point> observed = meters == null ? Set.of() : new HashSet<>();
                if (meters != null) for (var request : meters.values()) observed.add(request.point());
                var report = state.grid.tick(nodes, level.getGameTime(),
                        ExperimentalConfig.flag("misc/roundEnetLoss", true),
                        ExperimentalConfig.flag("misc/enableEnetCableMeltdown", true), observed,
                        new EnergyGrid.Context(restrictions(state, nodes), point -> {
                            Entry port = entry.getValue().get(point);
                            if (port.endpoint instanceof EnergyLoss.Owner shared) return shared.outputLoss();
                            return port.owner instanceof EnergyLoss.Owner holder ? holder.outputLoss() : null;
                        }, level.getRandom()::nextInt));
                Map<Point, Entry> previous = state.current;
                state.current = entry.getValue();
                state.report = report;
                entry.getValue().forEach((point, port) -> {
                    if (port.endpoint instanceof GeneratorEntity generator) generator.finishTurbine();
                    if (port.owner instanceof WireEntity wire && nodes.containsKey(point))
                        wire.sample(level, report.conducted.getOrDefault(point, 0));
                });
                effects(level, entry.getValue(), report);
                state.current.values().removeIf(port -> port.owner.isRemoved());
                notifyChanges(level, previous, state.current, false);
                notifyChanges(level, state.current, previous, true);
                if (meters != null) for (var request : meters.values())
                    request.receiver.accept(report.measurement(request.point));
            }
        } finally {
            pending.clear();
            METERS.get().clear();
        }
    }

    private static BlockPos block(Point point) { return new BlockPos(point.x(), point.y(), point.z()); }

    private static boolean loaded(ServerLevel level, BlockPos pos, int radius) {
        for (int x = (pos.getX() - radius) >> 4; x <= (pos.getX() + radius) >> 4; x++)
            for (int z = (pos.getZ() - radius) >> 4; z <= (pos.getZ() + radius) >> 4; z++)
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
        return true;
    }

    public static boolean signal(Level level, BlockPos pos, net.minecraft.world.Container upgrades, int start, int end) {
        if (!(level instanceof ServerLevel server) || !loaded(server, pos, 2)) return false;
        int inverters = 0;
        for (int i = start; i < end; i++) {
            var stack = upgrades.getItem(i);
            if (!stack.isEmpty() && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem())
                    .toString().equals(ic2.port.logic.RedstoneInput.INVERTER)) inverters++;
        }
        return ic2.port.logic.RedstoneInput.apply(server.getBestNeighborSignal(pos), inverters) > 0;
    }

    public static boolean signal(Level level, BlockPos pos) {
        // Redstone may query the next block through solid neighbours as well.
        return level instanceof ServerLevel server && loaded(server, pos, 2) && server.hasNeighborSignal(pos);
    }

    private static void effects(ServerLevel level, Map<Point, Entry> ports, EnergyGrid.Report report) {
        var shocks = new IdentityHashMap<LivingEntity, Integer>();
        for (var exposure : report.exposures) {
            // Within one path only the highest contact counts. Independent paths add up.
            var local = new IdentityHashMap<LivingEntity, Integer>();
            exposure.excess().forEach((point, amount) -> {
                for (var entity : level.getEntitiesOfClass(LivingEntity.class, new AABB(block(point)).inflate(1)))
                    local.merge(entity, amount, Math::max);
            });
            local.forEach((entity, amount) -> shocks.merge(entity, amount,
                    (a, b) -> (int)Math.min((long)a + b, Integer.MAX_VALUE)));
        }
        for (Point p : report.melted) {
            var owner = ports.get(p).owner;
            if (owner instanceof WireEntity wire) wire.melt(level);
            else if (!owner.isRemoved()) level.removeBlock(block(p), false);
        }
        for (Point p : report.stripped)
            if (ports.get(p).owner instanceof WireEntity wire && !wire.isRemoved()) wire.strip(level);
        if (!report.overloaded.isEmpty() && ExperimentalConfig.flag("misc/enableEnetExplosions", true)) {
            // As in EnergyCalculatorLeg, combine all pulses hitting the same main
            // endpoint, then offer protection to each of its physical sub-tiles.
            Map<EnergyNode, Integer> peaks = new IdentityHashMap<>();
            report.overloaded.forEach((point, amount) ->
                    peaks.merge(ports.get(point).endpoint, amount, Math::max));
            ports.forEach((point, entry) -> {
                Integer peak = peaks.get(entry.endpoint);
                if (peak != null) overload(level, block(point), entry, EnergyNode.voltage(peak));
            });
        }
        shocks.forEach((entity, amount) -> {
            if (entity.isAlive() && !ic2.port.equipment.Hazmat.shieldsDamage(entity))
                entity.hurtServer(level, ic2.port.equipment.Hazmat.electricity(level), Math.ceilDiv(amount, 64));
        });
    }

    private static void overload(ServerLevel level, BlockPos pos, Entry port, int tier) {
        if (!present(level, port.owner)) return;
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null || chunk.getBlockState(pos).isAir()) return;
        var physical = chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK);
        if (port.endpoint.onOverload(tier)
                || physical != port.endpoint && physical instanceof IOverloadHandler handler && handler.onOverload(tier))
            return;
        float power = 2.5f;
        var override = port.endpoint instanceof IExplosionPowerOverride main ? main
                : physical instanceof IExplosionPowerOverride sub ? sub : null;
        if (override != null) {
            if (!override.shouldExplode()) return;
            power = override.getExplosionPower(tier, power);
        }
        // A previous blast or callback may have replaced a neighbour. Never remove
        // a newly placed tile or fetch an unloaded chunk to apply a deferred effect.
        if (!present(level, port.owner) || level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != chunk
                || physical != chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK)) return;
        if (level.removeBlock(pos, false)) Explosions.overload(level, pos, power);
    }

    private static final class MachinePort implements EnergyNode {
        private final MachineEntity tile;
        private final Machine machine;
        private final boolean battery, generator;
        private final Side front;

        MachinePort(MachineEntity tile) {
            this.tile = tile;
            machine = tile.machine;
            battery = machine.id().equals("batbox");
            generator = machine.id().equals("generator");
            front = battery ? Side.valueOf(tile.getBlockState().getValue(FACING).name()) : null;
        }

        void devices() {
            int tier = machine.tier();
            if (battery || generator) {
                int moved = EnergizedItem.transfer(tile.getItem(battery ? 0 : 1), tier, machine.energy(), false);
                if (moved > 0) extractEu(moved);
            }
            if (!generator) {
                int moved = EnergizedItem.transfer(tile.getItem(battery ? 1 : 3), tier, demandedEu(), true);
                if (moved > 0) insertEu(moved);
            }
        }

        @Override public int sourceTier() { return battery || generator ? machine.tier() : -1; }
        @Override public int sinkTier() { return generator ? -1 : machine.sinkTier(); }
        @Override public boolean emitsTo(Side side) { return generator || side == front; }
        @Override public boolean acceptsFrom(Side side) { return !generator && side != front; }
        @Override public int availableEu() { return battery && (machine.energy() < 32 || !tile.storageOutput()) ? 0 : machine.energy(); }
        @Override public int demandedEu() { return machine.capacity() - machine.energy(); }
        @Override public void insertEu(int amount) { machine.insertEu(amount); tile.setChanged(); }
        @Override public void extractEu(int amount) { machine.extractEu(amount); tile.setChanged(); }
    }

    private EnergyNetwork() {}
}
