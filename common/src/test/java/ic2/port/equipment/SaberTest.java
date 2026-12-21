package ic2.port.equipment;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class SaberTest {
    @Test void tierThreeSaberDischargesOnlyNanoArmour() {
        assertEquals(3, Gear.NANO_SABER.tier());
        for (var piece : Gear.values()) {
            for (int charge : new int[]{0, 1, 47_999, 48_000, 48_001, 300_000, piece.capacity()}) {
                int drained = piece.name().startsWith("NANO_") && piece != Gear.NANO_SABER ?
                        Math.min(charge, 48_000) : 0;
                assertEquals(drained, piece.saberDrain(charge), piece.id());
            }
        }
    }
}
