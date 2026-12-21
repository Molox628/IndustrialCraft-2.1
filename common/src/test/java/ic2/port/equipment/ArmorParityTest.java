package ic2.port.equipment;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ArmorParityTest {
    private static final Gear.Slot[] SLOTS = {Gear.Slot.FEET, Gear.Slot.LEGS, Gear.Slot.CHEST, Gear.Slot.HEAD};
    private static final Gear[] NANO = {Gear.NANO_BOOTS, Gear.NANO_LEGGINGS, Gear.NANO_CHESTPLATE, Gear.NANO_HELMET};
    private static final Gear[] QUANTUM = {Gear.QUANTUM_BOOTS, Gear.QUANTUM_LEGGINGS, Gear.QUANTUM_CHESTPLATE, Gear.QUANTUM_HELMET};

    @Test void originalServerArmorAndFallEvent() throws IOException {
        Path file = Path.of("tools", "legacy", "armor.tsv");
        List<String> rows = Files.readAllLines(Files.exists(file) ? file : Path.of("..").resolve(file));
        assertEquals(1596, rows.size());
        for (String row : rows.subList(1, rows.size())) compare(row);
    }

    private static void compare(String row) {
        String[] fields = row.split("\t");
        String[] initial = fields[1].split(",");
        var charge = new EnumMap<Gear, Integer>(Gear.class);
        var hazmat = new EnumMap<Gear.Slot, Integer>(Gear.Slot.class);
        boolean sealed = true;
        Gear[] pieces = new Gear[4];
        for (int i = 0; i < 4; i++) {
            int eu = Integer.parseInt(initial[initial.length == 1 ? 0 : i]);
            switch (fields[0].charAt(i)) {
                case 'N' -> pieces[i] = NANO[i];
                case 'Q' -> pieces[i] = QUANTUM[i];
                case 'H' -> hazmat.put(SLOTS[i], 64);
                case '-' -> { }
                default -> fail(row);
            }
            if (pieces[i] != null) charge.put(pieces[i], eu);
            sealed &= hazmat.containsKey(SLOTS[i]) || pieces[i] == QUANTUM[i] && eu > 0;
        }
        float amount = Float.parseFloat(fields[3]);
        float expected = Float.parseFloat(fields[4]);
        if (fields[2].equals("fallEvent")) {
            var fall = SuitProtection.cushion(amount, pieces[0], Integer.parseInt(initial[0]), hazmat.getOrDefault(Gear.Slot.FEET, 0));
            assertEquals(expected, fall.cancelled() ? 0f : amount, row);
            assertEquals(Integer.parseInt(fields[5]), fall.eu()+fall.wear(), row);
            return;
        }
        boolean bypass = switch (fields[2]) {
            case "fall", "burning", "drowning", "magic", "generic", "inWall", "radiation" -> true;
            case "cactus", "fire", "lava", "electricity", "nuke" -> false;
            default -> throw new AssertionError(row);
        };
        boolean shield = sealed && List.of("fire", "lava", "electricity").contains(fields[2]);
        var hit = SuitProtection.apply(amount, bypass, shield, charge, hazmat);
        assertEquals(expected, hit.rawRemaining(), 1e-5, row);
        assertEquals(Math.max(0, expected), hit.remaining(), 1e-5, row);
        for (int i = 0; i < 4; i++) {
            int cost = pieces[i] != null ? hit.drain().getOrDefault(pieces[i], 0)
                    : hit.wear().getOrDefault(SLOTS[i], 0);
            assertEquals(Integer.parseInt(fields[5 + i]), cost, row + " " + SLOTS[i]);
        }
    }
}
