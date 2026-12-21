package ic2.port.equipment;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NuclearExposureTest {
    @Test void nuclearResourceTypeInExperimentalMetadataOrder() {
        List<String> names = List.of("uranium_pellet", "uranium_235", "uranium_238", "plutonium",
                "mox_pellet", "tiny_uranium_235", "tiny_uranium_238", "tiny_plutonium",
                "legacy_uranium_pellet", "legacy_mox_pellet", "rtg_pellet",
                "depleted_uranium", "depleted_dual_uranium", "depleted_quad_uranium",
                "depleted_mox", "depleted_dual_mox", "depleted_quad_mox");
        int[] seconds = {60,150,10,150,300,150,10,150,60,300,2,10,10,10,10,10,10};
        for (int i=0; i<names.size(); i++) {
            var exposure = NuclearExposure.of(names.get(i));
            assertEquals(seconds[i]*20, exposure.ticks, names.get(i));
            assertEquals(i == 2 || i == 6 || i == 10 ? 90 : 100, exposure.amplifier, names.get(i));
        }
    }

    @Test void activeRodExposureIsIndependentOfCellCountAndOfFuel() {
        for (String fuel : List.of("uranium","mox")) {
            for (String count : List.of("", "dual_", "quad_")) {
                var exposure = NuclearExposure.of(count + fuel + "_fuel_rod");
                assertEquals(200, exposure.ticks);
                assertEquals(100, exposure.amplifier);
            }
        }
        for (String other : List.of("fuel_rod", "uranium_ore", "uranium_block", "crushed_uranium",
                "purified_uranium", "lithium_fuel_rod", "tritium_fuel_rod", "containment_box"))
            assertNull(NuclearExposure.of(other), other);
    }
}
