package ic2.port.transport;

import ic2.api.energy.TeleporterStorage;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TransportTest {
    static class Storage implements TeleporterStorage {
        int stored;
        Storage(int initial) { stored=initial; }
        public int storedEu() { return stored; }
        public void useEu(int amount) { assertTrue(amount<=stored); stored-=amount; }
    }
    @Test void balancedCostAndNoPartialPayment() {
        var sources=List.of(new Storage(20),new Storage(70),new Storage(100));
        assertFalse(Teleport.pay(sources,191));
        assertTrue(Teleport.pay(sources,120));
        assertEquals(List.of(0,20,50),sources.stream().map(Storage::storedEu).toList());
        assertEquals(125594,Teleport.cost(1000,90));
    }
    @Test void simulateBeforeCommitAndNoMixing() {
        var pipe = new Reservoir(400);
        var tank = new Reservoir(32000);
        assertEquals(400,pipe.fill("ic2:coolant",Long.MAX_VALUE,true));
        assertEquals("",pipe.fluidId());
        pipe.fill("ic2:coolant",500,false);
        tank.fill("minecraft:water",100,false);
        assertEquals(0,Reservoir.transfer(pipe,tank,20));
        assertEquals(400,pipe.amount());
        tank.restore("ic2:coolant",31995);
        assertEquals(5,Reservoir.transfer(pipe,tank,20));
        assertEquals(395,pipe.amount());
        assertEquals(0,Reservoir.transfer(pipe,tank,20));
        assertEquals(0,Reservoir.transfer(pipe,pipe,10));
        assertEquals(395,pipe.drain("ic2:coolant",400,false));
        assertEquals("",pipe.fluidId());
        assertThrows(IllegalArgumentException.class,()->pipe.restore("",5));
    }
}
