package ic2.port.generation;

import ic2.port.logic.RubberTree;
import org.junit.jupiter.api.Test;
import static ic2.port.generation.Generation.*;
import static org.junit.jupiter.api.Assertions.*;

class GeneratorTest {
    @Test void windSimOriginalConstraints() {
        assertEquals(0,windFactor(0,63,256));
        assertEquals(0,windFactor(288,63,256));
        assertEquals(1,windFactor(159.5,63,256),1e-9);
        assertTrue(windFactor(158,63,256)<1);
        assertTrue(windFactor(161,63,256)<1);
    }
    @Test void radioisotopeStacks() {
        int[] expected = {0,1,2,4,8,16,32};
        for (int i=0; i<expected.length; i++) {
            assertEquals(expected[i],RT_GENERATOR.isotope(i));
            assertEquals(expected[i]*2,RT_HEAT_GENERATOR.isotope(i));
        }
        assertThrows(IllegalArgumentException.class, ()->RT_GENERATOR.isotope(7));
    }
    @Test void manualGeneratorLimits() {
        assertEquals(400,MANUAL_KINETIC_GENERATOR.crank(0,0,7));
        assertEquals(1000,MANUAL_KINETIC_GENERATOR.crank(800,2,7));
        assertEquals(0,MANUAL_KINETIC_GENERATOR.crank(0,10,7));
        assertEquals(0,MANUAL_KINETIC_GENERATOR.crank(0,0,6));
        assertEquals(200,motorOutput(800,2,400));
        assertEquals(16,motorOutput(16,8,500));
        assertEquals(1000,motorOutput(1100,12,2000));
    }
    @Test void tapAndRegrowth() {
        for(int n=0; n<3; n++) {
            int draw=n;
            assertEquals(new RubberTree.Tap(1,n+1), RubberTree.tap(2,bound -> draw));
        }
        for (int damage=0; damage<5; damage++) for(int reward=0; reward<5; reward++) {
            var values = java.util.List.of(damage,reward).iterator();
            var tap = RubberTree.tap(1,bound -> values.next());
            assertEquals(damage==0 ? 0 : 1,tap.state());
            assertEquals(reward==0 ? 2 : 0,tap.drops());
        }
        assertArrayEquals(new int[]{1,1,1,0,0,0,0,0},RubberTree.grow(20,bound->0).sides());
        assertEquals(4,RubberTree.grow(8,bound->bound-1).sides().length);
        assertEquals(0,RubberTree.grow(1,bound->0).sides().length);
    }
}
