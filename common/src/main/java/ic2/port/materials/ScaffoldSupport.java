package ic2.port.materials;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Query support from a single proposed scaffold without visiting an entire player structure.
 * Every path starts at a pillar and loses one unit per upward or horizontal edge.
 * Walking those edges in reverse limits the search to twelve steps plus vertical pillar checks.
 */
public final class ScaffoldSupport {
    public static final int WOOD=2, REINFORCED_WOOD=5, IRON=5, REINFORCED_IRON=12;
    public static final int GROUND=-1, UNLOADED=-2, AIR=0;

    @FunctionalInterface public interface Access {
        int read(int x,int y,int z);
    }
    public enum Result { SUPPORTED, UNSUPPORTED, UNKNOWN }

    private record Point(int x,int y,int z) {
        Point below() { return new Point(x,y-1,z); }
        Point move(int dx,int dz) { return new Point(x+dx,y,z+dz); }
    }
    private record Step(Point pos,int distance) {}

    public static Result evaluate(Access blocks,int x,int y,int z,int strength) {
        return new ScaffoldSupport(blocks).check(new Point(x,y,z),strength);
    }

    private final Access access;
    private final Map<Point,Integer> values = new HashMap<>();
    private final Map<Point,Boolean> pillars = new HashMap<>();
    private boolean unknown;

    private ScaffoldSupport(Access access) { this.access=access; }

    private int read(Point p) {
        int value=values.computeIfAbsent(p,q->access.read(q.x,q.y,q.z));
        if (value==UNLOADED) unknown=true;
        return value;
    }

    private boolean pillar(Point pos) {
        Point p=pos.below();
        while (!pillars.containsKey(p) && read(p)>0) p=p.below();
        boolean grounded=pillars.containsKey(p) ? pillars.get(p) : read(p)==GROUND;
        for (Point q=pos;!q.equals(p);q=q.below()) pillars.put(q,grounded);
        return grounded;
    }

    private Result check(Point start,int strength) {
        values.put(start,strength);
        Set<Point> visited=new HashSet<>();
        ArrayDeque<Step> queue=new ArrayDeque<>();
        queue.add(new Step(start,0));
        visited.add(start);
        while (!queue.isEmpty()) {
            Step step=queue.removeFirst();
            Point pos=step.pos();
            if (read(pos)>=step.distance() && pillar(pos)) return Result.SUPPORTED;
            if (step.distance()==REINFORCED_IRON) continue;
            for (Point neighbor : new Point[]{pos.below(),pos.move(1,0),pos.move(-1,0),pos.move(0,1),pos.move(0,-1)}) {
                if (visited.add(neighbor) && read(neighbor)>0) queue.addLast(new Step(neighbor,step.distance()+1));
            }
        }
        return unknown ? Result.UNKNOWN : Result.UNSUPPORTED;
    }
}
