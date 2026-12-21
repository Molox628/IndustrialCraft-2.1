package ic2.port.reactor;

import java.util.HashSet;
import org.junit.jupiter.api.Test;

import static ic2.port.reactor.ReactorLayout.*;
import static org.junit.jupiter.api.Assertions.*;

final class ReactorLayoutTest {
    @Test void temperatureTooltipUsesTheOriginalRatioAndHandlesTheFirstSync() {
        assertEquals(0.0,heatPercent(42,0));
        assertEquals(85.0,heatPercent(8500,10000));
        assertEquals(100.0,heatPercent(11500,11500));
        // Multiplying before division changes how the legacy %.2f tooltip rounds these values.
        assertEquals("0.22%",String.format(java.util.Locale.ROOT,"%.2f%%",heatPercent(27,12000)));
        assertEquals("0,22%",String.format(java.util.Locale.forLanguageTag("ru"),"%.2f%%",heatPercent(27,12000)));
    }

    @Test void projectedSlotsExcludeHiddenColumnsAndKeepTheFourTailPositions() {
        for (int chambers=0; chambers<=6; chambers++) {
            int shape = shape(chambers,chambers==6);
            int width = 3+chambers;
            var mapped = new HashSet<Integer>();
            assertEquals(6*width+4,exposedSize(shape));
            assertEquals(-1,physical(shape,-1));
            assertEquals(-1,physical(shape,exposedSize(shape)));
            for (int slot=0; slot<exposedSize(shape); slot++) {
                int actual=physical(shape,slot);
                assertTrue(mapped.add(actual),"Two exposed slots share "+actual);
                assertTrue(active(shape,actual));
                if (slot < 6*width) assertEquals(9*(slot/width)+slot%width,actual);
                else assertEquals(GRID+slot-6*width,actual);
            }
            for (int slot=0; slot<SIZE; slot++)
                assertEquals(active(shape,slot),mapped.contains(slot),"Missing or hidden "+slot);
        }
    }

    @Test void chamberChangesKeepEveryOldSlotAtItsSavedIndex() {
        assertEquals(54, GRID);
        assertEquals(58, SIZE);
        for (int chambers = 0; chambers <= 6; chambers++) {
            int shape = shape(chambers, false);
            assertEquals(chambers + 3, columns(shape));
            assertFalse(active(shape,-1));
            for (int slot = 0; slot < GRID; slot++) {
                assertEquals(slot % 9 < chambers + 3, active(shape,slot));
                assertEquals(26 + 18 * (slot % 9), x(slot));
                assertEquals(25 + 18 * (slot / 9), y(slot));
            }
            for (int slot=GRID;slot<SIZE;slot++) assertTrue(active(shape,slot));
            assertFalse(active(shape,SIZE));
            assertEquals(chambers == 6, fluid(shape(chambers,true)));
        }
        assertThrows(IllegalArgumentException.class, () -> shape(7,true));
        assertThrows(IllegalArgumentException.class, () -> shape(-1,false));
    }

    @Test void fourContainerSlotsRemainOutsideTheGrid() {
        int shape = shape(6,true);
        var pixels = new HashSet<Integer>();
        for (int slot = 0; slot < SIZE; slot++) {
            assertTrue(active(shape,slot));
            for (int i=0; i<16; i++)
                for (int j=0; j<16; j++)
                    assertTrue(pixels.add((y(slot)+j)*212+x(slot)+i));
        }
        assertFalse(active(shape,SIZE));
        assertEquals(8, x(COLD_INPUT));
        assertEquals(188, x(HOT_OUTPUT));
        assertEquals(25, y(EMPTY_INPUT));
        assertEquals(115, y(EMPTY_OUTPUT));
    }

    @Test void admissionDependsOnCurrentWidthModeAndWear() {
        for (var part : ReactorPart.values()) {
            assertEquals(part.active(), accepts(shape(1,false),3,part,0));
            assertFalse(accepts(shape(0,false),3,part,0));
            assertEquals(part.active(), accepts(shape(0,false),9,part,0));
            assertFalse(accepts(shape(6,true),COLD_INPUT,part,0));
            assertFalse(accepts(shape(6,true),8,part,-1));
            assertFalse(accepts(shape(6,true),8,part,part.capacity + 1));
            if (part.capacity > 0)
                assertEquals(part.kind != ReactorPart.Kind.CELL, accepts(shape(6,true),8,part,1));
        }
    }

    @Test void onlyCompleteUnblockedContainersTransferOncePerCycle() {
        CoolantCircuit circuit = new CoolantCircuit(true);
        circuit.restore(9001,999);
        var blocked = new CoolantCircuit.Cells(false,false);
        assertEquals(blocked,circuit.serviceCells(true,true));
        assertEquals(9001,circuit.input());
        assertEquals(999,circuit.output());
        circuit.convert(1);
        assertEquals(blocked,circuit.serviceCells(false,false));
        assertEquals(new CoolantCircuit.Cells(true,true),circuit.serviceCells(true,true));
        assertEquals(10000,circuit.input());
        assertEquals(0,circuit.output());
        assertEquals(blocked,circuit.serviceCells(true,true));
        circuit.convert(4000);
        assertEquals(new CoolantCircuit.Cells(false,true),circuit.serviceCells(false,true));
        assertEquals(6000,circuit.input());
        assertEquals(3000,circuit.output());
        assertEquals(new CoolantCircuit.Cells(true,false),circuit.serviceCells(true,false));
        assertEquals(7000,circuit.input());
        assertEquals(3000,circuit.output());
    }
}
