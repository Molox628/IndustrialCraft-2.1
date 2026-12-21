package ic2.port.explosion;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static ic2.port.explosion.Blast.*;
import static org.junit.jupiter.api.Assertions.*;

final class BlastTest {
    @Test void materialThresholds() {
        assertEquals(.5, AIR);
        assertEquals(1.7,absorption(Type.NORMAL,false,0,false),1e-9);
        assertEquals(3.5,absorption(Type.NORMAL,false,6,false),1e-9);
        assertEquals(18.5,absorption(Type.HEAT,false,6,false),1e-9);
        assertEquals(1.5,absorption(Type.NUCLEAR,true,100,false));
        assertEquals(1.5,absorption(Type.ELECTRICAL,true,100,false));
        assertEquals(31.7,absorption(Type.NORMAL,true,100,false),1e-9);
        assertEquals(STOP,absorption(Type.NORMAL,false,-1,false));
        assertEquals(AIR,absorption(Type.NORMAL,false,3600000,false));
        assertTrue(absorption(Type.NORMAL,false,3600000,true)>1000);
    }

    @Test void lowerBuildBoundaryAndOcclusion() {
        Set<Integer> layers=new HashSet<>();
        var blast=new Blast(.5,-61.5,.5,10,-64,319);
        blast.trace((x,y,z)->{
            assertTrue(y>=-64);
            return y==-61 ? STOP : 1.7;
        },null);
        blast.forEach((x,y,z,consumed)->layers.add(y));
        assertEquals(Set.of(-64,-63,-62),layers);
        assertTrue(blast.consumed(0,-62,0));
        assertFalse(blast.consumed(0,-64,0));
        assertFalse(blast.consumed(0,320,0));
    }

    @Test void dropBoundaryAndUniqueVisitsInOriginalOrder() {
        var blast=new Blast(-.5,316.5,-.5,8,-64,319);
        blast.trace((x,y,z)->{
            assertTrue(y<=319);
            return 1.7;
        },null);
        var order=new ArrayList<Integer>();
        blast.forEach((x,y,z,consumed)->{
            assertFalse(consumed);
            order.add(y*10000+z*100+x);
        });
        assertTrue(order.size()>25);
        assertEquals(order.stream().distinct().sorted().toList(),order);
        assertTrue(order.contains(319*10000-101));
    }

    @Test void entitiesSampledOnlyAtOffsetsFourAndTwelve() {
        var blast=new Blast(.5,75.5,.5,8,-64,319);
        var samples=new java.util.HashMap<Integer,Integer>();
        blast.trace((x,y,z)->AIR,(x,y,z,step,left)->{
            assertEquals(8-.5*step,left);
            samples.merge(step,1,Integer::sum);
        });
        // ceil(pi / atan(1/20)) = 63. Sample every eighth row and column.
        assertEquals(java.util.Map.of(4,128,12,128),samples);
        assertThrows(IllegalArgumentException.class,()->new Blast(0,5,0,Float.NaN,-64,319));
    }

    @Test void aHardShellStopsAllHitsAndAThermalVentCannotRemoveItsOwnMachine() {
        var blast=new Blast(.5,0,.5,1,-64,319);
        blast.trace((x,y,z)->absorption(Type.HEAT,false,6,false),(x,y,z,s,p)->fail("vent damage"));
        blast.forEach((x,y,z,noDrop)->fail("vent destroyed a machine"));
        var shell=new Blast(.5,0,.5,10,-64,319);
        shell.trace((x,y,z)->Math.max(Math.abs(x),Math.max(Math.abs(y),Math.abs(z)))==1 ? STOP : AIR,
                (x,y,z,s,p)->fail("damage through a closed shield"));
    }
}
