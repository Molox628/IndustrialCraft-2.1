package ic2.port.devices;

import ic2.api.transport.FluidPort;
import ic2.port.transport.Reservoir;
import java.util.List;
import org.junit.jupiter.api.Test;

import static ic2.port.devices.Electrolysis.*;
import static ic2.port.devices.LiquidExchange.*;
import static ic2.port.reactor.CoolantCircuit.HOT;
import static ic2.port.reactor.CoolantCircuit.COLD;
import static org.junit.jupiter.api.Assertions.*;

final class DeviceRulesTest {
    @Test void electrolysisRequiresAllTwoHundredTicksAndBothDestinations() {
        var input=new Reservoir(8000);
        input.fill(INPUT,40,false);
        var down=new Reservoir(26);
        var up=new Reservoir(13);
        var cycle=new Cycle(6400,0,false);
        for (int i=1; i<200; i++) {
            cycle=advance(cycle.energy(),cycle.progress(),input,down,up);
            assertEquals(new Cycle(6400-32*i,i,true),cycle);
            assertEquals(40,input.amount());
            assertEquals(0,up.amount()+down.amount());
        }
        assertEquals(new Cycle(32,0,false),advance(32,199,input,null,up));
        assertEquals(new Cycle(31,0,false),advance(31,199,input,down,up));
        assertEquals(new Cycle(32,0,false),advance(32,199,input,down,down));
        assertEquals(new Cycle(32,0,false),advance(32,199,input,down,new Reservoir(12)));
        assertEquals(new Cycle(32,0,false),advance(32,199,input,down,null));
        assertEquals(new Cycle(0,0,true),advance(32,199,input,down,up));
        assertEquals(0,input.amount());
        assertEquals(26,down.drain(DOWN,100,true));
        assertEquals(13,up.drain(UP,100,true));
    }

    @Test void shortCommitToEitherTankRollsBackBeforeDebitingInput() {
        var water=new Reservoir(8000);
        water.fill(INPUT,40,false);
        var full=new Reservoir(100);
        var partial=new Reservoir(100);
        FluidPort shortTank=new FluidPort() {
            @Override public long fill(String id,long amount,boolean simulate) {
                return partial.fill(id,simulate ? amount : amount-1,simulate);
            }
            @Override public long drain(String id,long amount,boolean simulate) {
                return partial.drain(id,amount,simulate);
            }
            @Override public String fluidId() { return partial.fluidId(); }
        };
        for (boolean below : List.of(false,true)) {
            assertEquals(new Cycle(32,0,false),advance(32,199,water,below ? shortTank : full,below ? full : shortTank));
            assertEquals(40,water.amount());
            assertEquals(0,partial.amount()+full.amount());
        }
    }

    @Test void hotInputAndHeatAreConservedEvenWithOneMillibucketOfSpace() {
        var exchange=new LiquidExchange();
        for (var input : List.of(HOT,LAVA)) {
            String output=PRODUCTS.get(input);
            exchange.restore(input,2000,output,1999,0);
            assertEquals(0,exchange.exchange(10,20));
            assertEquals(1,exchange.exchange(100,20));
            assertEquals(1999,exchange.input());
            assertEquals(2000,exchange.output());
            assertEquals(20,exchange.heat());
            assertEquals(0,exchange.exchange(100,20));
            assertEquals(20,exchange.draw(200,100,1));
            assertEquals(5,exchange.drain(output,5,false));
            assertEquals(5,exchange.exchange(100,20));
            assertEquals(80,exchange.draw(100,100,1));
            assertEquals(0,exchange.draw(100,100,1));
            assertEquals(100,exchange.previous(2));
            assertEquals(20,exchange.draw(100,100,2));
            assertEquals(20,exchange.previous(3));
            assertEquals(0,exchange.previous(6));
            assertEquals(1994,exchange.input());
            assertEquals(0,exchange.heat());
        }
    }

    @Test void exchangerCannotMixFluidsOrManufactureCells() {
        var exchange=new LiquidExchange();
        exchange.restore(HOT,100,LAVA,99,5000);
        assertEquals(100,exchange.heat());
        assertEquals(0,exchange.output());
        assertEquals(0,exchange.fill(LAVA,1,false));
        assertEquals(0,exchange.fill(COLD,1,false));
        exchange.restore(HOT,100,PAHOEHOE,1,0);
        assertEquals(0,exchange.exchange(100,20));
        assertEquals(100,exchange.input());
        assertEquals(new Container("minecraft:bucket",LAVA),empty("minecraft:lava_bucket"));
        assertEquals(new Container("ic2:fluid_cell",HOT),empty("ic2:hot_coolant_cell"));
        assertEquals(new Container("ic2:pahoehoe_lava_bucket",PAHOEHOE),fillContainer("minecraft:bucket",PAHOEHOE));
        assertEquals(new Container("ic2:coolant_cell",COLD),fillContainer("ic2:fluid_cell",COLD));
        assertNull(fillContainer("ic2:coolant_cell",COLD));
        assertNull(empty("minecraft:water_bucket"));
    }

    @Test void cokeKilnPausesOnlyWhileItsStructureAndRecipeRemainValid() {
        assertEquals(new KilnCycle(1780,"coal",false,false),KilnCycle.advance(1780,"coal",true,"coal",false));
        assertEquals(new KilnCycle(1780,"coal",false,false),KilnCycle.advance(1780,"coal",true,"",true));
        assertEquals(new KilnCycle(0,"",true,true),KilnCycle.advance(1780,"coal",true,"coal",true));
        assertEquals(new KilnCycle(0,"",true,true),KilnCycle.advance(1780,"",true,"log",true));
        assertEquals(new KilnCycle(20,"log",true,false),KilnCycle.advance(1780,"coal",true,"log",true));
        assertEquals(new KilnCycle(0,"",false,false),KilnCycle.advance(1780,"coal",false,"coal",true));
        assertEquals(new KilnCycle(0,"",false,false),KilnCycle.advance(1780,"coal",true,"stone",true));
    }

    @Test void nearestConnectedSectionSplitsExactlyTwoEuAmongActiveSources() {
        assertEquals(List.of(-4,4),MagneticPole.nearest(i->Math.abs(i)>=4 ? List.of(i) : List.of()));
        assertEquals(List.of(7),MagneticPole.nearest(i->i==-2 ? null : Math.abs(i)>=7 ? List.of(i) : List.of()));
        assertEquals(List.of(),MagneticPole.nearest(i->i==21 ? List.of(i) : List.of()));
        assertEquals(List.of(20),MagneticPole.nearest(i->i==20 ? List.of(i) : List.of()));
        assertEquals(List.of(),MagneticPole.nearest(i->i==0 ? null : List.of(i)));
        for (int n=1; n<=8; n++) {
            int[] totals=new int[n];
            for (int t=0; t<n; t++) {
                int paid=0;
                for (int i=0; i<n; i++) {
                    int share=MagneticPole.cost(i,n,t);
                    totals[i]+=share;
                    paid+=share;
                }
                assertEquals(2,paid);
            }
            for (int total : totals) assertEquals(2,total);
        }
    }

    @Test void motionMatchesFenceMetalAndSlowModes() {
        assertEquals(.075*1.03,MagneticPole.accelerate(0,false,false,false),1e-9);
        assertEquals(.5,MagneticPole.accelerate(1,false,false,false));
        assertEquals(1.5,MagneticPole.accelerate(2,true,false,false));
        assertEquals(.1,MagneticPole.accelerate(1,true,true,false));
        assertEquals(-.4,MagneticPole.accelerate(-.4,true,true,true));
        assertTrue(MagneticPole.metal("minecraft:chainmail_boots"));
        assertTrue(MagneticPole.metal("ic2:nano_boots"));
        assertFalse(MagneticPole.metal("ic2:rubber_boots"));
        assertFalse(MagneticPole.metal("minecraft:diamond_boots"));
    }
}
