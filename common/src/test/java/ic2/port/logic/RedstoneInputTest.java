package ic2.port.logic;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RedstoneInputTest {
    @Test void inversionPreservesAnalogStrength() {
        for (int signal = 0; signal <= 15; signal++) {
            assertEquals(signal, RedstoneInput.apply(signal, 0));
            assertEquals(15 - signal, RedstoneInput.apply(signal, 1));
            assertEquals(signal, RedstoneInput.apply(signal, 2));
            assertEquals(15 - signal, RedstoneInput.apply(signal, 3));
        }
    }

    @Test void onlyRedstoneSensitiveMachinesAcceptInverters() {
        for (String name : Machine.ids()) {
            boolean supported = name.equals("centrifuge") || name.equals("blast_furnace");
            assertEquals(supported, new Machine(name).accepts(7, RedstoneInput.INVERTER), name);
        }
    }
}
