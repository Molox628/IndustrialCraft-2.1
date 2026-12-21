package ic2.port.reactor;

import org.junit.jupiter.api.Test;

import static ic2.port.reactor.CoolantCircuit.*;
import static org.junit.jupiter.api.Assertions.*;

class CoolantCircuitTest {
    @Test void simulatedWaterAndDrainHaveNoSideEffects() {
        var circuit = new CoolantCircuit(true);
        assertEquals(10_000, circuit.fill(WATER, Long.MAX_VALUE, true));
        assertEquals("", circuit.inputId());
        assertEquals(0, circuit.input());
        assertEquals(0, circuit.fill(WATER, -100, false));
        assertEquals(0, circuit.fill(HOT_WATER, 50, false));
        assertEquals(1320, circuit.fill(WATER, 1320, false));
        assertEquals(0, circuit.fill(COLD, 1, true));
        circuit.convert(300);
        assertEquals(300, circuit.drain(HOT_WATER, 500, true));
        assertEquals(0, circuit.drain(HOT, 500, false));
        assertEquals(300, circuit.output());
        assertEquals(1020, circuit.input());
        assertEquals(300, circuit.drain(HOT_WATER, Long.MAX_VALUE, false));
        assertEquals("", circuit.fluidId());
        assertEquals(0, circuit.drain(HOT_WATER, 1, false));
    }

    @Test void switchingBatchesCannotMixEitherTankOrTransformTheLastProduct() {
        var circuit = new CoolantCircuit(true);
        circuit.restore(0, 1000, false, true);
        assertEquals(HOT_WATER, circuit.fluidId());
        assertEquals(1000, circuit.fill(COLD, 1000, false));
        assertEquals(0, circuit.transferable());
        assertThrows(IllegalArgumentException.class, () -> circuit.convert(1));
        assertEquals(new Cells(false,true), circuit.serviceCells(WATER,true));
        assertEquals(1000, circuit.transferable());
        circuit.convert(1000);
        assertEquals(HOT,circuit.fluidId());
        assertEquals(new Cells(true,false), circuit.serviceCells(WATER,false));
        assertEquals(0,circuit.transferable());
        assertEquals(1000,circuit.drain(HOT,1000,false));
        circuit.convert(1000);
        assertEquals(HOT_WATER,circuit.fluidId());
        assertEquals(1000,circuit.drain(HOT_WATER,1000,false));
        assertEquals(0,circuit.input()+circuit.output());
    }

    @Test void reloadedTanksKeepIndependentIdentitiesAndCapacityLimits() {
        var circuit = new CoolantCircuit(true);
        circuit.restore(9100,9900,true,false);
        assertEquals(WATER,circuit.inputId());
        assertEquals(HOT,circuit.fluidId());
        assertEquals(0,circuit.transferable());
        assertFalse(circuit.serviceCells(WATER,false).emptied());
        assertEquals(9100,circuit.input());
        circuit.restore(9100,9900,true,true);
        assertEquals(100,circuit.transferable());
        circuit.convert(100);
        assertEquals(0,circuit.transferable());
        assertEquals(9000,circuit.input());
        assertEquals(10_000,circuit.output());
        var exchanger = new CoolantCircuit(false);
        assertThrows(IllegalArgumentException.class, () -> exchanger.restore(10,10,true,false));
        assertEquals(0,exchanger.fill(WATER,100,false));
    }

    @Test void oneReactorVentHeatsWaterUsingTheConfiguredRatioWithoutConsumingFuel() {
        var circuit = new CoolantCircuit(true);
        circuit.fill(WATER,1000,false);
        var reactor = new Reactor(9,5);
        reactor.set(0,0,new Reactor.Cell(ReactorPart.REACTOR_HEAT_VENT,0));
        var tick = reactor.cycle(false,true,circuit.transferable(),40f,1);
        assertEquals(0,tick.heat());
        assertEquals(200,tick.coolantUsed());
        circuit.convert(tick.coolantUsed());
        assertEquals(HOT_WATER,circuit.fluidId());
        assertEquals(800,circuit.input());
        assertEquals(200,circuit.output());
        assertEquals(0, reactor.cycle(false,true,circuit.transferable(),40f,1).coolantUsed());
    }
}
