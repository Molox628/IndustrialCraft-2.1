package ic2.port.materials;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static ic2.port.materials.ScaffoldSupport.*;
import static ic2.port.materials.ScaffoldSupport.Result.*;
import static org.junit.jupiter.api.Assertions.*;

class ScaffoldSupportTest {
    @Test void strengthDropsByOnePerEdgeAndPillarsPropagateVertically() {
        for (int strength : new int[]{WOOD,IRON,REINFORCED_WOOD,REINFORCED_IRON}) {
            Access world=(x,y,z)->{
                if (z!=0 || x<0) return AIR;
                if (x==0 && y==0) return GROUND;
                if (x==0 && y>0 && y<60) return WOOD;
                if (x==0 && y==60) return strength;
                return y==60 ? WOOD : AIR;
            };
            assertEquals(SUPPORTED,evaluate(world,strength,60,0,WOOD));
            assertEquals(UNSUPPORTED,evaluate(world,strength+1,60,0,REINFORCED_IRON));
        }
    }

    @Test void aMissingChunkCannotAuthorisePlacementOrDestroyAnExistingSpan() {
        Access world=(x,y,z)->x>=16?UNLOADED:AIR;
        assertEquals(UNKNOWN,evaluate(world,15,60,0,WOOD));
        assertEquals(UNSUPPORTED,evaluate(world,14,60,0,WOOD));
    }

    @Test void strengthCannotTravelDownOrAcrossEmptyCells() {
        Access world=(x,y,z)->z!=0?AIR:x==0?(y==0?GROUND:y>0 && y<4?IRON:AIR)
                : (x==1 || x==2) && y==3 ? WOOD : AIR;
        assertEquals(UNSUPPORTED,evaluate(world,2,2,0,WOOD));
        assertEquals(SUPPORTED,evaluate(world,1,2,0,WOOD));
        assertEquals(UNSUPPORTED,evaluate(world,3,2,0,WOOD));
        assertEquals(SUPPORTED,evaluate(world,1,4,0,WOOD));
    }

    /** Independent forward propagation over a whole connected structure, as in BlockScaffold. */
    @Test void reverseSearchMatchesForwardPropagationForMixedLattices() {
        Random random=new Random(28222);
        int[] type={AIR,AIR,AIR,WOOD,WOOD,IRON,REINFORCED_IRON};
        for (int trial=0;trial<150;trial++) {
            int[][] cells=new int[7][13], scores=new int[7][13];
            for (int x=0;x<13;x++) {
                cells[0][x]=random.nextInt(4)==0 ? GROUND : AIR;
                boolean pillar=cells[0][x]==GROUND;
                for(int y=1;y<7;y++) {
                    int strength=cells[y][x]=type[random.nextInt(type.length)];
                    pillar&=strength>0;
                    scores[y][x]=pillar ? strength : -1;
                }
            }
            for (int pass=0;pass<13;pass++) for (int y=1;y<7;y++) for(int x=0;x<13;x++) {
                if (cells[y][x]<=0) continue;
                int best=y>1?scores[y-1][x]:-1;
                if (x>0) best=Math.max(best,scores[y][x-1]);
                if (x<12) best=Math.max(best,scores[y][x+1]);
                scores[y][x]=Math.max(scores[y][x],best-1);
            }
            Access read=(x,y,z)->x<0||x>=13||y<0||y>=7||z!=0 ? AIR : cells[y][x];
            for (int y=1;y<7;y++) for (int x=0;x<13;x++) if (cells[y][x]>0)
                assertEquals(scores[y][x]>=0?SUPPORTED:UNSUPPORTED,evaluate(read,x,y,0,cells[y][x]));
        }
    }
}
