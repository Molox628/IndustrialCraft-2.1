package ic2.port.energy;

import ic2.api.energy.EnergyLoss;
import ic2.api.energy.NodeStats;
import ic2.port.energy.EnergyRoutes.Faces;
import ic2.port.energy.EnergyRoutes.Route;
import ic2.port.energy.EnergyRoutes.Step;
import java.lang.ref.WeakReference;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;
import ic2.api.energy.EnergyNode;
import ic2.api.energy.Side;

import java.util.*;

/**
 * One dimension, one tick. Only the caller's snapshot of ticking positions is traversed.
 * As in EnergyCalculatorLeg, choose one least-loss route per sink, then allow a packet to
 * satisfy several demands. Source budgets and available space predate all transfers.
 */
public final class EnergyGrid {
    public record Point(int x, int y, int z) {
        public Point relative(Side s) { return new Point(x + s.dx, y + s.dy, z + s.dz); }
    }
    /** Internal sources may emit differently sized packets in the same simulation tick. */
    public interface PacketLimits {
        int packetLimit(int index, int nominal);
    }
    public record Exposure(Map<Point, Integer> excess) {}
    /** Per-port side masks are sampled by the server from physical add-on blocks. */
    public record Access(int inputs, int outputs) {}
    public record Context(Map<Point, Access> restrictions, Function<Point, EnergyLoss> losses,
                          IntUnaryOperator random) {
        static final Context DEFAULT = new Context(Map.of(), null, null);
    }

    /** EnergyCalculatorLeg.getNodeStats credits delivered EU to every node on the route.
     * Only the peak packet (including cable losses) determines the meter's voltage reading. */
    public static final class Measurement {
        private long input, output;
        private long peak;

        public long input() { return input; }
        public long output() { return output; }
        public int voltage() {
            // Unlike the endpoint rating, this legacy readout can be -1 for a 1 or 2 EU packet.
            return EnergyNode.voltage(peak / 1000.0);
        }
        private void record(long in, long out, long packet) {
            input += in;
            output += out;
            peak = Math.max(peak, packet);
        }
    }

    public static final class Report {
        private Set<Point> watched = Set.of();
        private final List<Flow> flows = new ArrayList<>();
        private Map<Point, Point> aliases = Map.of();

        /** Null means that this position was not watched or was not in the network. */
        public Measurement measurement(Point point) { return watched.contains(point) ? read(point, false) : null; }

        /** Add-ons can request the last tick after distribution, without pre-registering a meter. */
        public NodeStats stats(Point point) {
            if (flows.isEmpty()) return NodeStats.IDLE;
            var result = read(point, true);
            return new NodeStats(result.input / 1000.0, result.output / 1000.0, result.voltage());
        }

        private Measurement read(Point point, boolean precise) {
            Point anchor = aliases.getOrDefault(point, point);
            var result = new Measurement();
            for (Flow flow : flows) {
                long amount = precise ? flow.milliEu : flow.amount;
                if (anchor.equals(flow.source)) result.record(0, amount, flow.peak);
                else if (anchor.equals(flow.target)) result.record(amount, 0, flow.peak);
                else for (Step step = flow.last; step.previous() != null; step = step.previous())
                    if (step.at().equals(point)) {
                        result.record(amount, amount, flow.peak);
                        break;
                    }
            }
            return result;
        }
        public final Map<Point, Integer> conducted = new HashMap<>();
        public final Set<Point> melted = new HashSet<>();
        public final Set<Point> stripped = new HashSet<>();
        public final Map<Point, Integer> overloaded = new HashMap<>();
        public final List<Exposure> exposures = new ArrayList<>();
        public long delivered;
        public long lost;
    }

    /** One record per used path, even for multiple packets. Never references live endpoints. */
    private static final class Flow {
        final Point source, target;
        final Step last;
        long amount, milliEu, peak;
        boolean dangerous;

        Flow(Point source, Point target, Step last) {
            this.source = source;
            this.target = target;
            this.last = last;
        }
    }

    private record Source(List<Point> ports, int packet, int packets, int offered) {
        Point from() { return ports.getFirst(); }
    }

    private final EnergyRoutes paths = new EnergyRoutes();
    long routeSearches() { return paths.searches(); }

    // Compatibility for stateless API implementations without persistent storage.
    // A new source at the old coordinates must never inherit an earlier source's debt.
    private record TransientLoss(WeakReference<EnergyNode> source, EnergyLoss loss) {}
    private final Map<Point, TransientLoss> fallback = new HashMap<>();

    private EnergyLoss lossFor(Source source, EnergyNode node, Function<Point, EnergyLoss> losses) {
        EnergyLoss saved = losses == null ? null : losses.apply(source.from());
        if (saved != null) return saved;
        if (node instanceof EnergyLoss.Owner owner) return owner.outputLoss();
        TransientLoss account = null;
        for (var port : source.ports) {
            account = fallback.get(port);
            if (account != null) break;
        }
        if (account == null) account = new TransientLoss(new WeakReference<>(node), new EnergyLoss());
        for (var port : source.ports) fallback.put(port, account);
        return account.loss;
    }

    public Report tick(Map<Point, EnergyNode> nodes, long tick, boolean roundDown, boolean effects) {
        return tick(nodes, tick, roundDown, effects, Set.of());
    }

    public Report tick(Map<Point, EnergyNode> nodes, long tick, boolean roundDown, boolean effects,
                       Set<Point> observed) {
        return tick(nodes, tick, roundDown, effects, observed, Context.DEFAULT);
    }

    /** The game supplies a persistent account per physical producer and its world RNG.
     * Pure callers can omit the RNG for deterministic source and sink rotation. */
    public Report tick(Map<Point, EnergyNode> nodes, long tick, boolean roundDown, boolean effects,
                       Set<Point> observed, Context context) {
        Report report = new Report();
        if (!observed.isEmpty()) {
            report.watched = new HashSet<>();
            for (Point point : observed) {
                var node = nodes.get(point);
                if (node instanceof Cable || node != null && (node.sourceTier() >= 0 || node.sinkTier() >= 0))
                    report.watched.add(point);
            }
        }
        if (!fallback.isEmpty()) fallback.entrySet().removeIf(entry -> {
            var owner = entry.getValue().source.get();
            return owner == null || owner != nodes.get(entry.getKey());
        });
        List<Source> sources = new ArrayList<>();
        var demand = new IdentityHashMap<EnergyNode, Integer>();
        Map<EnergyNode, Long> physicalDemand = roundDown ? Map.of() : new IdentityHashMap<>();
        var producers = new IdentityHashMap<EnergyNode, Source>();
        var ports = new IdentityHashMap<EnergyNode, Faces>();
        int sinks = 0;
        for (var entry : nodes.entrySet()) {
            EnergyNode node = entry.getValue();
            if (node instanceof Cable) continue;
            Point p = entry.getKey();
            if (ports.containsKey(node)) {
                // Adjacent reactor chambers share one pulse budget, membership and demand.
                Source current = producers.get(node);
                if (current != null) current.ports.add(p);
                if (report.aliases.isEmpty()) report.aliases = new HashMap<>();
                report.aliases.put(p, ports.get(node).anchor());
                continue;
            }
            int tier = node.sourceTier(), sinkTier = node.sinkTier();
            Faces faces = Faces.of(p, node, sinkTier, tier);
            ports.put(node, faces);
            if (faces.outputs() != 0) {
                int available = node.availableEu(), packets = node.sourcePackets();
                if (available > 0 && packets > 0) {
                    int packet = EnergyNode.packetSize(tier);
                    int offered = (int)Math.min(available, (long)packet * packets);
                    Source source = new Source(new ArrayList<>(List.of(p)), packet, packets, offered);
                    sources.add(source);
                    producers.put(node, source);
                }
            }
            if (faces.inputs() != 0) {
                sinks++;
                int wanted = node.demandedEu();
                if (wanted > 0) demand.put(node, wanted);
            }
        }
        if (nodes.isEmpty()) paths.clear();
        if (sources.isEmpty() || demand.isEmpty()) return report;
        paths.prepare(nodes, ports, context.restrictions);
        int first = offset(context.random, sources.size(), tick);
        for (int index = 0; index < sources.size() && !demand.isEmpty(); index++) {
            Source source = sources.get((first + index) % sources.size());
            List<Route> routes = paths.from(source.ports, sinks);
            if (routes.isEmpty()) continue;
            int start = (tick & 3) == 0 ? 0 : offset(context.random, routes.size(), tick - tick / 4);
            EnergyNode origin = nodes.get(source.from());
            EnergyLoss account = roundDown ? null : lossFor(source, origin, context.losses);
            int remainder = roundDown ? 0 : account.milliEu();
            int remaining = source.offered;
            long available = remaining * 1000L;
            Flow[] traffic = null;
            for (int i = 0; i < source.packets && remaining > 0 && !demand.isEmpty(); i++) {
                int packetCap = source.packet;
                if (origin instanceof PacketLimits ordered) packetCap = Math.min(packetCap,ordered.packetLimit(i,packetCap));
                if (packetCap <= 0) break;
                int offer = Math.min(packetCap, remaining);
                int left = offer;
                long packet = Math.min(available, packetCap * 1000L);
                for (int j = 0; j < routes.size() && left > 0; j++) {
                    int path = (start + j) % routes.size();
                    Route route = routes.get(path);
                    Step last = route.last();
                    EnergyNode sink = nodes.get(route.target());
                    int wanted = demand.getOrDefault(sink, 0);
                    if (wanted <= 0 || left * 1000L <= last.resistance()) continue;
                    long resistance = (long)last.resistance() + remainder;
                    int loss = (int)(resistance / 1000);
                    // A split packet spends its exact remaining power on each path.
                    // Previously accrued fractions affect inventory debits, not voltage.
                    long lineLoss = roundDown ? loss * 1000L : last.resistance();
                    if (packet <= lineLoss) continue;
                    long room = wanted * 1000L;
                    if (!roundDown) {
                        Long limit = physicalDemand.get(sink);
                        if (limit != null) room = Math.min(room, limit);
                    }
                    long input = Math.min(room, packet - lineLoss);
                    int sent = Math.min(wanted, left - loss);
                    // A genuine fractional packet can settle the last whole EU of
                    // accumulated losses. Check that its destination would accept it.
                    // Otherwise even a 1 EU/t source would stall permanently at 1 EU owed.
                    boolean settle = sent == 0;
                    int offered = settle ? 1 : sent;
                    int rejected = sink.injectEnergy(route.direction(), offered, EnergyNode.voltage(input / 1000.0), settle);
                    if (rejected < 0 || rejected > offered)
                        throw new IllegalStateException("Invalid EU rejection " + rejected + " of " + offered);
                    if (rejected == offered) continue;
                    int amount = sent - rejected;
                    long accepted = rejected > 0 ? Math.min(input, amount * 1000L) : input;
                    long conducted = accepted + lineLoss;
                    packet -= conducted;
                    available -= conducted;
                    if (wanted == sent || rejected > 0 || accepted == room) demand.remove(sink);
                    else {
                        demand.put(sink, wanted - amount);
                        if (!roundDown) physicalDemand.put(sink, room - accepted);
                    }
                    if (!roundDown) remainder = (int)(resistance % 1000);
                    int debit = amount + loss;
                    left -= debit;
                    report.delivered += amount;
                    report.lost += loss;
                    if (traffic == null) traffic = new Flow[routes.size()];
                    Flow flow = traffic[path];
                    if (flow == null) {
                        flow = new Flow(source.from(), ports.get(sink).anchor(), last);
                        traffic[path] = flow;
                        report.flows.add(flow);
                    }
                    flow.amount += amount;
                    flow.milliEu += accepted;
                    flow.peak = Math.max(flow.peak, conducted);
                    if (effects && (conducted > last.effectLimit() * 1000L
                            || input > EnergyNode.packetSize(sink.sinkTier()) * 1000L))
                        flow.dangerous = true;
                    if (last.detector() && amount > 0) {
                        for (Step link = last; link.previous() != null; link = link.previous()) {
                            if (((Cable)nodes.get(link.at())).material() == Cable.Material.DETECTOR)
                                report.conducted.merge(link.at(), amount, EnergyGrid::sum);
                        }
                    }
                }
                if (offer == left) break;
                remaining -= offer - left;
            }
            if (remaining != source.offered) {
                if (!roundDown) account.restore(remainder);
                origin.extractEu(source.offered - remaining);
                if (traffic != null) for (int i = 0; i < traffic.length; i++)
                    if (traffic[i] != null && traffic[i].dangerous)
                        consequences(routes.get(i), traffic[i].peak, nodes, report);
            }
        }
        report.stripped.removeAll(report.melted);
        return report;
    }

    private static int offset(IntUnaryOperator random, int size, long rotation) {
        return size == 1 ? 0 : random == null ? Math.floorMod(-rotation, size) : random.applyAsInt(size);
    }

    private static int sum(int a, int b) { return (int)Math.min((long)a + b, Integer.MAX_VALUE); }

    private static void consequences(Route route, long peak, Map<Point, EnergyNode> nodes, Report report) {
        boolean conductorOverload = false;
        Map<Point, Integer> shocks = null;
        for (Step link = route.last(); link.previous() != null; link = link.previous()) {
            Cable cable = (Cable)nodes.get(link.at());
            // The legacy threshold is capacity + 1, compared with a strict greater-than.
            if (peak > (cable.material().capacity + 1) * 1000L) {
                report.melted.add(link.at());
                conductorOverload = true;
            } else if (peak > 9_001_000) {
                report.stripped.add(link.at());
                conductorOverload = true;
            }
            int shock = (int)(peak / 1000) - cable.absorption();
            if (shock > 0) {
                if (shocks == null) shocks = new HashMap<>();
                shocks.put(link.at(), shock);
            }
        }
        if (shocks != null) report.exposures.add(new Exposure(shocks));
        if (!conductorOverload && peak > EnergyNode.packetSize(nodes.get(route.target()).sinkTier()) * 1000L)
            report.overloaded.merge(route.target(), (int)Math.ceilDiv(peak, 1000), Math::max);
    }
}
