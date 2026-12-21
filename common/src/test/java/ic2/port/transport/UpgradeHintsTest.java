package ic2.port.transport;

import ic2.port.transport.UpgradeHints.Line;
import java.text.DecimalFormatSymbols;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class UpgradeHintsTest {
    @Test void overclockersUseTheOriginalTwoDecimalPercentagesForTheWholeStack() {
        // Values from the 2.8.222 formula under Java 8, including the first zero
        // duration displayed by the tooltip and the largest normal item stack.
        percentages(1, "70", "160");
        percentages(2, "49", "256");
        percentages(3, "34.3", "409.6");
        percentages(5, "16.81", "1048.58");
        percentages(16, "0.33", "184467.44");
        percentages(27, "0.01", "32451855.37");
        percentages(28, "0", "51922968.59");
        percentages(64, "0", "1157920892373166");
    }

    private static void percentages(int count, String duration, String power) {
        var separator = DecimalFormatSymbols.getInstance().getDecimalSeparator();
        assertEquals(List.of(new Line("overclocker.time", duration.replace('.', separator)),
                        new Line("overclocker.power", power.replace('.', separator))),
                UpgradeHints.passive("overclocker_upgrade", count), "stack size " + count);
    }

    @Test void storageAndTierAddUpWhileTheRemoteDisplaysAnExponentAndTheInverterHasNoParameter() {
        for (int count = 1; count <= 64; count++) {
            assertEquals(List.of(new Line("storage", Integer.toString(count * 10000))),
                    UpgradeHints.passive("energy_storage_upgrade", count));
            assertEquals(List.of(new Line("transformer", Integer.toString(count))),
                    UpgradeHints.passive("transformer_upgrade", count));
            assertEquals(List.of(new Line("redstone", null)),
                    UpgradeHints.passive("redstone_inverter_upgrade", count));
            assertEquals(List.of(new Line("remote_interface", Integer.toString(count))),
                    UpgradeHints.passive("remote_interface_upgrade", count));
        }
        assertTrue(UpgradeHints.passive("overclocker_upgrade", 0).isEmpty());
    }

    @Test void allSixTransportUpgradesKeepTheirOwnSingleDirectionalHint() {
        for (String action : List.of("ejector_upgrade", "pulling_upgrade"))
            for (String variant : List.of("", "advanced_", "fluid_"))
                assertTrue(UpgradeHints.passive(variant + action, 64).isEmpty());
        var names = List.of("any", "bottom", "top", "north", "south", "west", "east");
        for (int i = 0; i < names.size(); i++) assertEquals(names.get(i), UpgradeHints.side(i));
        assertEquals("any", UpgradeHints.side(-1));
        assertEquals("any", UpgradeHints.side(7));
        assertTrue(UpgradeHints.passive("other_upgrade", 1).isEmpty());
    }
}
