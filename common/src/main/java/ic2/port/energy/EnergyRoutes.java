package ic2.port.energy;

import ic2.api.energy.EnergyNode;
import ic2.api.energy.Side;
import ic2.port.energy.EnergyGrid.Access;
import ic2.port.energy.EnergyGrid.Point;

import java.util.*;

/**
 * Least-loss paths for one dimension. Only immutable positions, conductor values and
 * face masks survive a tick. The cache cannot keep a level, block entity or EU balance
 * alive. A topology comparison also catches unloaded chunks and dynamic redstone gates.
 */
final class EnergyRoutes {
    private static final Side[] SIDES = Side.values();
    private static final int MAX_SOURCES = 4096;
    private static final int MAX_STEPS = 131_072;

    /** Ports of a single machine share an anchor even if the machine is not offering EU. */
    record Faces(Point anchor, int inputs, int outputs) {
        static Faces of(Point anchor, EnergyNode node, int sinkTier, int sourceTier) {
            int inputs = 0, outputs = 0;
            for (Side side : SIDES) {
                if (sinkTier >= 0 && node.acceptsFrom(side)) inputs |= 1 << side.ordinal();
                if (sourceTier >= 0 && node.emitsTo(side)) outputs |= 1 << side.ordinal();
            }
            return new Faces(anchor, inputs, outputs);
        }

        boolean accepts(Side side) { return (inputs & (1 << side.ordinal())) != 0; }
        boolean emits(Side side) { return (outputs & (1 << side.ordinal())) != 0; }
    }

    record Step(Point at, int resistance, Step previous, int depth, int effectLimit, boolean detector) {
        Step append(Point point, Cable cable) {
            int limit = Math.min(9001, Math.min(cable.absorption(), cable.material().capacity + 1));
            return new Step(point, resistance + cable.material().loss, this, depth + 1,
                    Math.min(limit, effectLimit), detector || cable.material() == Cable.Material.DETECTOR);
        }
    }

    record Route(Point target, Side direction, Step last) {}

    // Keep adjacency alongside the immutable electrical state. Re-routing one local
    // component then needs neither six temporary coordinates per visit nor a new
    // distance map per producer. Search numbers distinguish independent traversals.
    private static final class Cell {
        final Point pos;
        final Cell[] adjacent = new Cell[SIDES.length];
        Object state; // Cable or Faces
        long visited;
        int distance;

        Cell(Point pos, Object state) {
            this.pos = pos;
            this.state = state;
        }
    }

    private final Map<Point, Cell> topology = new HashMap<>();
    private final Map<Point, List<Route>> cached = new HashMap<>();
    private int storedSteps;
    private long searches;

    long searches() { return searches; }

    void clear() {
        topology.clear();
        cached.clear();
        storedSteps = 0;
    }

    private Cell add(Point pos, Object state) {
        var cell = new Cell(pos, state);
        for (var side : SIDES) {
            Cell next = topology.get(pos.relative(side));
            if (next == null) continue;
            cell.adjacent[side.ordinal()] = next;
            next.adjacent[side.opposite().ordinal()] = cell;
        }
        topology.put(pos, cell);
        return cell;
    }

    private static Object state(Point pos, EnergyNode node, Map<EnergyNode, Faces> ports,
                                Map<Point, Access> restrictions) {
        if (node instanceof Cable cable) return cable;
        Faces faces = ports.get(node);
        Access local = restrictions.get(pos);
        if (local == null) return faces;
        return new Faces(faces.anchor, faces.inputs & local.inputs(), faces.outputs & local.outputs());
    }

    /** Compare actual keys and state, never just hashes. Reuse unchanged layouts. */
    void prepare(Map<Point, EnergyNode> nodes, Map<EnergyNode, Faces> ports, Map<Point, Access> restrictions) {
        if (topology.isEmpty()) {
            nodes.forEach((pos, node) -> add(pos, state(pos, node, ports, restrictions)));
            return;
        }
        Set<Cell> changed = null;
        for (var entry : nodes.entrySet()) {
            Point pos = entry.getKey();
            Object state = state(pos, entry.getValue(), ports, restrictions);
            Cell cell = topology.get(pos);
            if (cell == null || !state.equals(cell.state)) {
                if (changed == null) changed = new HashSet<>();
                if (cell == null) cell = add(pos, state);
                else {
                    if (cell.state instanceof Faces previous) forget(previous.anchor);
                    cell.state = state;
                }
                changed.add(cell);
            }
        }
        if (topology.size() != nodes.size()) {
            for (var it = topology.entrySet().iterator(); it.hasNext();) {
                var entry = it.next();
                if (nodes.containsKey(entry.getKey())) continue;
                if (changed == null) changed = new HashSet<>();
                Cell removed = entry.getValue();
                changed.add(removed);
                for (Side side : SIDES) {
                    Cell neighbour = removed.adjacent[side.ordinal()];
                    if (neighbour != null) neighbour.adjacent[side.opposite().ordinal()] = null;
                }
                if (removed.state instanceof Faces previous) forget(previous.anchor);
                it.remove();
            }
        }
        if (changed == null || cached.isEmpty()) return;
        // Seed both sides of a break, including vanished positions. Connectivity here
        // deliberately ignores masks and paint: a newly opened gate can join circuits
        // that were previously separate. Reaching any port invalidates its main source.
        if (changed.size() * 2L >= topology.size()) {
            cached.clear();
            storedSteps = 0;
            return;
        }
        var queue = new ArrayDeque<>(changed);
        while (!queue.isEmpty() && !cached.isEmpty()) {
            Cell cell = queue.removeFirst();
            if (cell.state instanceof Faces faces) forget(faces.anchor);
            for (var next : cell.adjacent)
                if (next != null && changed.add(next)) queue.addLast(next);
        }
    }

    private void forget(Point origin) {
        var previous = cached.remove(origin);
        if (previous != null) for (var route : previous) storedSteps -= 1 + route.last.depth;
    }

    List<Route> from(List<Point> ports, int sinkCount) {
        Point origin = ports.getFirst();
        List<Route> routes = cached.get(origin);
        if (routes != null) return routes;
        searches++;
        routes = search(ports, sinkCount);
        // Bound retained memory even on a huge mesh. Paths can share predecessors,
        // but charge their full length against the limit to keep the bound simple.
        if (cached.size() < MAX_SOURCES) {
            long size = 0;
            for (Route route : routes) size += 1L + route.last.depth;
            if (size <= MAX_STEPS - storedSteps) {
                cached.put(origin, routes);
                storedSteps += (int)size;
            }
        }
        return routes;
    }

    private List<Route> search(List<Point> ports, int sinkCount) {
        Faces origin = (Faces)topology.get(ports.getFirst()).state;
        if (origin.inputs != 0) sinkCount--;
        if (sinkCount <= 0) return List.of();
        var queue = new PriorityQueue<>(Comparator.comparingInt(Step::resistance));
        var found = new HashSet<Point>();
        var result = new ArrayList<Route>();
        // A link counts half of each neighbour's inner resistance. A complete path
        // therefore pays 0.002 EU for both endpoints plus every cable's resistance.
        for (Point port : ports) queue.add(new Step(port, 2, null, 0, Integer.MAX_VALUE, false));
        while (!queue.isEmpty()) {
            Step path = queue.remove();
            Cell current = topology.get(path.at);
            if (path.previous != null && current.distance != path.resistance) continue;
            for (Side side : SIDES) {
                if (current.state instanceof Faces port && !port.emits(side)) continue;
                Cell next = current.adjacent[side.ordinal()];
                if (next == null) continue;
                if (next.state instanceof Cable cable) {
                    if (current.state instanceof Cable previous && !previous.color().connects(cable.color())) continue;
                    if (path.resistance >= Integer.MAX_VALUE - cable.material().loss) continue;
                    int resistance = path.resistance + cable.material().loss;
                    if (next.visited == searches && resistance >= next.distance) continue;
                    next.visited = searches;
                    next.distance = resistance;
                    queue.add(path.append(next.pos, cable));
                } else if (next.state instanceof Faces target && !target.anchor.equals(origin.anchor)
                        && target.accepts(side.opposite()) && found.add(target.anchor)) {
                    result.add(new Route(next.pos, side, path));
                    if (result.size() == sinkCount) return result;
                }
            }
        }
        return result;
    }
}
