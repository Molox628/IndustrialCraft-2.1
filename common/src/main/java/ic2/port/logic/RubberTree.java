package ic2.port.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

/** Random draws and state transitions from BlockRubWood, WorldGenRubTree and ItemTreetap. */
public final class RubberTree {
    public static final int PLAIN = 0, DRY = 1, WET = 2;
    public record Tap(int state, int drops) {}

    public static Tap tap(int state, IntUnaryOperator random) {
        return switch (state) {
            case WET -> new Tap(DRY, random.applyAsInt(3) + 1);
            // Hand tapping a dry hole makes two independent rolls. ItemTreetap ejects twice on success.
            case DRY -> new Tap(random.applyAsInt(5) == 0 ? PLAIN : DRY, random.applyAsInt(5) == 0 ? 2 : 0);
            default -> new Tap(PLAIN, 0);
        };
    }

    public record Leaf(int x, int y, int z, int distance) {}
    public record Tree(int[] sides, List<Leaf> leaves) {}

    public static Tree grow(int available, IntUnaryOperator random) {
        if (available < 2) return new Tree(new int[0],List.of());
        int height = Math.min(8,available);
        height -= random.applyAsInt(height / 2 + 1);
        int[] sides = new int[height];
        var leaves = new ArrayList<Leaf>();
        int chance = 25;
        // Original worldgen draws each whorl before deciding if the next log has a resin hole.
        for (int y=0; y<height; y++) {
            if (random.applyAsInt(100) <= chance) {
                sides[y] = 1 + random.applyAsInt(4);
                chance -= 10;
            }
            if (height<4 || height<7 && y>1 || y>2) {
                int edge = Math.max(1,y+4-height);
                for (int x=-2; x<=2; x++) for (int z=-2; z<=2; z++) {
                    int dx=Math.abs(x), dz=Math.abs(z);
                    if (dx+dz==0 || dx==2 && dz==2) continue;
                    if (dx<=1 && dz<=1 || random.applyAsInt(edge)==0)
                        leaves.add(new Leaf(x,y,z,dx+dz));
                }
            }
        }
        for (int i=0; i<=height/4+random.applyAsInt(2); i++)
            leaves.add(new Leaf(0,height+i,0,i+1));
        return new Tree(sides,List.copyOf(leaves));
    }

    public static boolean shouldGrow(int light, IntUnaryOperator random) {
        return light >=9 && random.applyAsInt(30)==0;
    }
    private RubberTree() {}
}
