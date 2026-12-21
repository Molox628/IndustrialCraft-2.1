package ic2.port.crops;

import java.util.ArrayList;
import java.util.List;

/** The 2.8.222 container order is independent of the indices in existing worlds. */
enum FarmLayout {
    MATRON(192, 11, 138, 82, List.of("transformer_upgrade", "energy_storage_upgrade",
            "pulling_upgrade", "advanced_pulling_upgrade", "fluid_pulling_upgrade")),
    HARVESTER(166, 15, 19, 37, List.of("transformer_upgrade", "energy_storage_upgrade",
            "ejector_upgrade", "advanced_ejector_upgrade"));

    // Both tiles advertise energy upgrades but never apply upgradeSlot's tier/storage modifiers.
    static final int TIER = 1, CAPACITY = 10000, TANK = 2000;
    record Cell(int slot, int x, int y) {}
    final int height, battery, boltX, boltY;
    final List<String> upgrades;
    final List<Cell> cells;

    FarmLayout(int height, int battery, int boltX, int boltY, List<String> upgrades) {
        this.height = height;
        this.battery = battery;
        this.boltX = boltX;
        this.boltY = boltY;
        this.upgrades = upgrades;
        var slots = new ArrayList<Cell>();
        if (battery == 11) {
            slots.add(new Cell(battery, 134, 80));
            for (int i = 0; i < 7; i++) slots.add(new Cell(i, 8 + 18 * i, 80));
            slots.add(new Cell(8, 49, 27));
            slots.add(new Cell(10, 67, 27));
            slots.add(new Cell(7, 57, 56));
            slots.add(new Cell(9, 75, 56));
        } else {
            slots.add(new Cell(battery, 16, 53));
            for (int i = 0; i < 15; i++) slots.add(new Cell(i, 48 + i % 5 * 18, 17 + i / 5 * 18));
        }
        for (int i = 0; i < 4; i++) slots.add(new Cell(battery + i + 1, 152, (battery == 11 ? 26 : 8) + i * 18));
        cells = List.copyOf(slots);
    }

    boolean upgrade(String id) {
        return id.startsWith("ic2:") && upgrades.contains(id.substring(4));
    }
    boolean automaticInput(int slot) {
        return slot >= 0 && slot < (this == MATRON ? 9 : 15);
    }
    boolean automaticOutput(int slot) {
        return this == MATRON ? slot == 9 || slot == 10 : slot >= 0 && slot < 15;
    }
}
