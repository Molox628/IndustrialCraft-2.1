package ic2.port.generation;

import ic2.port.logic.RubberTree;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class RubberTreeTest {
    @Test void growthRequiresLightAndOneOfThirtyDraws() {
        for (int light=0;light<9;light++)
            assertFalse(RubberTree.shouldGrow(light,b -> { throw new AssertionError("drew in darkness"); }));
        for (int i=0;i<30;i++) {
            final int draw=i;
            assertEquals(i==0,RubberTree.shouldGrow(9,b -> { assertEquals(30,b); return draw; }));
        }
    }
    @Test void foliageRollsBetweenTrunkHoles() {
        var bounds = new ArrayList<Integer>();
        var tree = RubberTree.grow(8,b -> {bounds.add(b); return 0;});
        assertEquals(List.of(5,100,4,100,4,100,4,100),bounds.subList(0,8));
        assertEquals(Collections.nCopies(12,1),bounds.subList(8,20));
        assertEquals(100,bounds.get(20));
        assertEquals(103,tree.leaves().size());
        assertEquals(new RubberTree.Leaf(0,10,0,3),tree.leaves().getLast());
    }
    @Test void crownsStayConnectedToBoundedTrunks() {
        var random = new Random(222);
        for (int room=0;room<=12;room++) for (int n=0;n<128;n++) {
            var tree=RubberTree.grow(room,random::nextInt);
            int height=tree.sides().length;
            assertTrue(height <= Math.min(8,room));
            assertEquals(room<2,height==0);
            assertTrue(Arrays.stream(tree.sides()).filter(h->h!=0).count()<=3);
            assertTrue(Arrays.stream(tree.sides()).allMatch(h->h>=0 && h<=4));
            assertEquals(tree.leaves().size(),new HashSet<>(tree.leaves()).size());
            for (var leaf : tree.leaves()) {
                assertTrue(leaf.y()>=0 && leaf.y()<=height+height/4+1);
                assertTrue(leaf.distance()>=1 && leaf.distance()<=4);
                if (leaf.y()>=height) assertTrue(leaf.x()==0 && leaf.z()==0);
                else {
                    assertTrue(leaf.x()!=0 || leaf.z()!=0);
                    assertTrue(height<4 || leaf.y()>1 && (height<7 || leaf.y()>2));
                    assertEquals(Math.abs(leaf.x())+Math.abs(leaf.z()),leaf.distance());
                }
            }
        }
    }
}
