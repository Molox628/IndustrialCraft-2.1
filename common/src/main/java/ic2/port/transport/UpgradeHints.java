package ic2.port.transport;

import java.text.DecimalFormat;
import java.util.List;

/** ItemUpgradeModule.addInformation in Experimental 2.8.222. The percentages
 * describe the stack itself, before rounding a particular machine's cycle. */
final class UpgradeHints {
    private static final List<String> SIDES = List.of("any", "bottom", "top", "north", "south", "west", "east");

    static String side(int direction) {
        return SIDES.get(direction >= 1 && direction <= 6 ? direction : 0);
    }

    record Line(String key, String value) {}

    static List<Line> passive(String name, int count) {
        if (count < 1) return List.of();
        return switch (name) {
            case "overclocker_upgrade" -> {
                var format = new DecimalFormat("0.##");
                yield List.of(new Line("overclocker.time", format.format(100.0 * Math.pow(0.7, count))),
                        new Line("overclocker.power", format.format(100.0 * Math.pow(1.6, count))));
            }
            case "transformer_upgrade" -> List.of(new Line("transformer", Integer.toString(count)));
            case "energy_storage_upgrade" -> List.of(new Line("storage", Integer.toString(10000 * count)));
            case "redstone_inverter_upgrade" -> List.of(new Line("redstone", null));
            case "remote_interface_upgrade" -> List.of(new Line("remote_interface", Integer.toString(count)));
            default -> List.of();
        };
    }

    private UpgradeHints() {}
}
