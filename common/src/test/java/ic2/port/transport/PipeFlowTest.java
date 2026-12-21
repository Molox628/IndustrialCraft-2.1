package ic2.port.transport;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PipeFlowTest {
    private static final String WATER = "minecraft:water";
    private static Reservoir tank(int capacity, int amount) {
        var tank = new Reservoir(capacity);
        if (amount > 0) tank.fill(WATER,amount,false);
        return tank;
    }

    @Test void wholeVolumesFirstThenRateLimitedDeviceExports() {
        var source = tank(400,300);
        var large = tank(9600,0);
        var left = tank(1000,0);
        var right = tank(1000,0);
        var flow = new PipeFlow(source,source);
        flow.outlet(left);
        flow.pipe(large,0);
        flow.outlet(right);
        flow.distribute(n -> fail("no remainder"));
        assertEquals(150,large.amount());
        assertEquals(130,source.amount());
        assertEquals(10,left.amount());
        assertEquals(10,right.amount());
    }

    @Test void spareMilliBucketsVisitDistinctSides() {
        var source = tank(400,2);
        var flow = new PipeFlow(source,source);
        var targets = new Reservoir[3];
        for (int i=0; i<3; i++) flow.outlet(targets[i] = tank(400,0));
        flow.distribute(n -> 0);
        assertEquals(1,targets[0].amount());
        assertEquals(1,targets[1].amount());
        assertEquals(0,targets[2].amount());
        assertEquals(0,source.amount());
    }

    @Test void partialAcceptanceDoesNotRedistributeLostSharesOrMixFluids() {
        var source = tank(400,270);
        var full = tank(400,399);
        var other = tank(400,0);
        other.fill("minecraft:lava",100,false);
        var output = tank(400,0);
        var flow = new PipeFlow(source,source);
        flow.pipe(other,100);
        flow.outlet(full);
        flow.outlet(output);
        flow.distribute(n -> 0);
        assertEquals(100,other.amount());
        assertEquals("minecraft:lava",other.fluidId());
        assertEquals(400,full.amount());
        assertEquals(10,output.amount());
        assertEquals(259,source.amount());
    }

    @Test void aRejectedExternalShareRemainsInThePipe() {
        var source = tank(2400,825);
        var local = tank(1000,0);
        var flow = new PipeFlow(source,source);
        flow.outlet(local);
        int[] requested = {0};
        flow.outlet(budget -> { requested[0] += budget; return 0; });
        flow.distribute(n -> 0);
        assertEquals(60,requested[0]);
        assertEquals(60,local.amount());
        assertEquals(765,source.amount());
        assertEquals(WATER,source.fluidId());
    }

    @Test void nativeOutletAndOrdinaryOutletShareOneRateLimit() {
        var source = tank(400,115);
        var local = tank(1000,0);
        var foreign = tank(1000,0);
        var flow = new PipeFlow(source,source);
        flow.outlet(local);
        flow.outlet(budget -> Reservoir.transfer(source,foreign,Math.min(6,budget)));
        flow.distribute(n -> 0);
        assertEquals(10,local.amount());
        assertEquals(6,foreign.amount());
        assertEquals(99,source.amount());
        assertEquals(115,source.amount()+local.amount()+foreign.amount());
    }

    @Test void irregularSixWayJunctionsConserveFluid() {
        var random = new Random(642026L);
        for (int i=0; i<2000; i++) {
            var source = tank(9600,random.nextInt(9601));
            var flow = new PipeFlow(source,source);
            var targets = new Reservoir[6];
            int expected = source.amount();
            for (int face=0; face<6; face++) {
                int limit = random.nextBoolean() ? 400 : 9600;
                var next = targets[face] = tank(limit,random.nextInt(limit+1));
                expected += next.amount();
                if (random.nextBoolean()) flow.pipe(next,next.amount());
                else flow.outlet(next);
            }
            flow.distribute(random::nextInt);
            int actual = source.amount();
            for (var next : targets) {
                assertTrue(next.amount() >= 0 && next.amount() <= next.capacity);
                actual += next.amount();
            }
            assertEquals(expected,actual);
        }
    }

    @Test void onlyAnAcceptingDeviceHasPriorityForTheLastMilliBucket() {
        for (int amount = 1; amount <= 400; amount += 2) {
            var source = tank(400,amount);
            var pipe = tank(400,0);
            var output = tank(1000,0);
            var flow = new PipeFlow(source,source);
            flow.pipe(pipe,0);
            flow.outlet(output);
            flow.distribute(n -> fail("a receiver takes the remainder"));
            assertEquals(amount / 2,pipe.amount());
            assertEquals(Math.min(20,(amount+1)/2),output.amount());
            assertEquals(amount,pipe.amount()+source.amount()+output.amount());
        }
    }

    @Test void fullReceiverLeavesTheRemainderForAPipe() {
        var source = tank(400,1);
        var pipe = tank(400,0);
        var full = tank(400,400);
        var flow = new PipeFlow(source,source);
        flow.outlet(full);
        flow.pipe(pipe,0);
        flow.distribute(n -> { assertEquals(1,n); return 0; });
        assertEquals(1,pipe.amount());
        assertEquals(0,source.amount());
        assertEquals(400,full.amount());
    }

    @Test void twoSpareUnitsAreSharedByTwoReceiversBeforeReversingDirection() {
        var source = tank(400,2);
        var a = tank(400,0);
        var b = tank(400,0);
        var flow = new PipeFlow(source,source);
        flow.pipe(tank(400,0),0);
        flow.pipe(tank(400,0),0);
        flow.outlet(a);
        flow.outlet(b);
        flow.distribute(n -> fail("one unit per receiver"));
        assertEquals(0,source.amount());
        assertEquals(1,a.amount());
        assertEquals(1,b.amount());
    }
}
