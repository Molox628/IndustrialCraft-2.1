package ic2.port.matter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;

class MemoryReadoutTest {
    @Test void reproducesScannerPricesAndRejectsInvalidOldData() {
        assertEquals("24.1 mB",MemoryReadout.volume(24.10159310182532));
        assertEquals("120 mB",MemoryReadout.volume(120));
        assertEquals("10 µB",MemoryReadout.volume(0.01));
        assertEquals("1 B",MemoryReadout.volume(1000));
        assertEquals("0 B",MemoryReadout.volume(0));
        assertEquals("",MemoryReadout.volume(Double.NaN));
        assertEquals("",MemoryReadout.volume(-1));
        assertEquals("",MemoryReadout.volume(Double.POSITIVE_INFINITY));
    }
}
