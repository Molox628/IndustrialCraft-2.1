package ic2.port.automation;

import ic2.port.transport.Reservoir;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AutomationTest {
    private static Reservoir water(int amount) {
        var source = new Reservoir(1000);
        source.fill("minecraft:water", amount, false);
        return source;
    }

    @Test void evenSplitRedistributesSmallRemaindersAndRejectsWrongFluids() {
        var source = water(1000);
        var small = water(911);
        var a = water(0);
        var b = water(0);
        var lava = new Reservoir(500);
        lava.fill("minecraft:lava", 10, false);
        assertEquals(1000, Automation.distribute(source, List.of(small, a, b, lava), false));
        assertEquals(1000, small.amount());
        assertEquals(10, lava.amount());
        assertEquals(911, a.amount() + b.amount());
        assertTrue(Math.abs(a.amount() - b.amount()) <= 1);
        assertEquals(0, source.amount());
    }

    @Test void tinyRemaindersFollowEnumFacingOrderAmongAcceptingPorts() {
        var source = water(8);
        var first = water(0);
        var second = water(0);
        var third = water(0);
        assertEquals(8,Automation.distribute(source,List.of(water(1000),first,second,third),false));
        assertEquals(4,first.amount());
        assertEquals(2,second.amount());
        assertEquals(2,third.amount());
        assertEquals(0,source.amount());
    }

    @Test void priorityFillsInOrderAndKeepsExcessAtSource() {
        var source = water(1000);
        var first = water(800);
        var second = water(900);
        assertEquals(300, Automation.distribute(source, List.of(first, second), true));
        assertEquals(700, source.amount());
        first.drain("minecraft:water", 900, false);
        second.drain("minecraft:water", 900, false);
        assertEquals(700, Automation.distribute(source, List.of(first, second), true));
        assertEquals(800, first.amount());
        assertEquals(100, second.amount());
    }

    @Test void rejectedNativeOfferIsRedistributedWithoutChargingTheSourceTwice() {
        for (boolean priority : new boolean[]{false,true}) {
            var source = water(217);
            var small = water(980);
            var receiver = water(0);
            Reservoir.Outlet rejected = (limit,simulate) -> simulate ? limit : 0;
            var routes = List.of(rejected,source.outlet(small),source.outlet(receiver));
            assertEquals(217,Automation.distributeTo(source,routes,priority));
            assertEquals(1000,small.amount());
            assertEquals(197,receiver.amount());
            assertEquals(0,source.amount());
        }
    }

    @Test void refusedOrUnavailableDestinationsKeepEveryMilliBucket() {
        var source = water(613);
        Reservoir.Outlet absent = (limit,simulate) -> 0;
        Reservoir.Outlet changed = (limit,simulate) -> simulate ? limit : 0;
        assertEquals(0,Automation.distributeTo(source,List.of(absent,changed),false));
        assertEquals(0,Automation.regulate(changed,235,10,20,false));
        assertEquals(613,source.amount());
        assertEquals("minecraft:water",source.fluidId());
    }

    @Test void regulatorChecksPeriodPowerAndPartialAcceptance() {
        var tank = water(950);
        var supply = water(1000);
        assertEquals(0, Automation.regulate(supply, tank, 125, 9, 20, false));
        assertEquals(0, Automation.regulate(supply, tank, 125, 10, 21, false));
        assertEquals(50, Automation.regulate(supply, tank, 125, 10, 21, true));
        assertEquals(950, supply.amount());
        assertEquals(0, Automation.regulate(supply, tank, 125, 10, 40, false));
        assertEquals(1000, tank.amount());
    }

    @Test void sortingRequiresSpaceAndEnergyForAnEntireFilterBatch() {
        assertEquals(2, Automation.batch(2, 3, 2, 40));
        assertEquals(0, Automation.batch(2, 1, 2, 40));
        assertEquals(0, Automation.batch(2, 3, 1, 40));
        assertEquals(0, Automation.batch(2, 3, 2, 39));
        assertEquals(80, Automation.CRAFT_COST * Automation.CRAFT_TICKS);
    }

    @Test void priorityListSurvivesSaveAndCannotLoopIntoIntake() {
        var routing = new Automation.Priority();
        routing.restore(new int[]{5, 4, 1});
        routing.toggle(4, 2);
        routing.toggle(4, 2);
        routing.toggle(2, 2);
        assertArrayEquals(new int[]{5, 1, 4}, routing.order());
        routing.exclude(5);
        assertThrows(IllegalArgumentException.class, () -> routing.restore(new int[]{4, 4}));
        assertThrows(IllegalArgumentException.class, () -> routing.restore(new int[]{6}));
        assertArrayEquals(new int[]{1, 4}, routing.order());
    }
}
