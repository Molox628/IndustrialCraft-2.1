package ic2.port.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class GaugeUnitsTest {
    @ParameterizedTest
    @CsvSource({"0,'0 '", "32,'32 '", "999,'999 '", "1000,1 k", "16000,16 k", "12345,12.35 k",
            "127000,127 k", "999999,1000 k", "1000000,1 M", "2147483647,2.147 G",
            "9223372036854775807,9.223 E"})
    void prefixesAreChosenBeforeRounding(long units, String expected) {
        assertEquals(expected, GaugeUnits.amount(units));
    }

    @Test void energyTooltip() {
        assertEquals("0 /600  EU", GaugeUnits.energy(0,600));
        assertEquals("32 /40 k EU", GaugeUnits.energy(32,40000));
        assertEquals("1.2 M/10 M EU", GaugeUnits.energy(1200000,10000000));
    }
}
