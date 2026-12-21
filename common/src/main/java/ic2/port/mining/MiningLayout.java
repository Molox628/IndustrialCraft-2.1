package ic2.port.mining;

import ic2.port.mining.Mining.Machine;
import java.util.ArrayList;
import java.util.List;

import static ic2.port.mining.Mining.Machine.*;

/** Coordinates and order from ContainerMiner, ContainerAdvMiner and guidef/pump.xml. */
public record MiningLayout(Machine kind, int height, List<Cell> cells, List<String> upgrades) {
    public record Cell(int slot, int x, int y, String name) {}
    public record Button(int x, int y, int u, int v, int width, String name) {}
    public static final List<Button> BUTTONS = List.of(
            new Button(133, 101, 192, 32, 36, "reset"),
            new Button(123, 27, 228, 32, 18, "mode"),
            new Button(129, 45, 192, 47, 18, "silktouch"));

    private static final List<String> ITEMS = List.of("ejector_upgrade", "advanced_ejector_upgrade",
            "pulling_upgrade", "advanced_pulling_upgrade");
    private static final MiningLayout BASIC = build(MINER, ITEMS);
    private static final MiningLayout ADVANCED = build(ADVANCED_MINER,
            List.of("overclocker_upgrade", "transformer_upgrade", "redstone_inverter_upgrade"));
    private static final MiningLayout FLUID = build(PUMP, List.of("overclocker_upgrade", "transformer_upgrade",
            "energy_storage_upgrade", "ejector_upgrade", "advanced_ejector_upgrade", "pulling_upgrade",
            "advanced_pulling_upgrade", "fluid_ejector_upgrade"));

    public static MiningLayout of(Machine kind) {
        return switch (kind) {
            case MINER -> BASIC;
            case ADVANCED_MINER -> ADVANCED;
            case PUMP -> FLUID;
        };
    }
    private static MiningLayout build(Machine kind, List<String> upgrades) {
        var slots = new ArrayList<Cell>();
        switch (kind) {
            case MINER -> {
                slots.add(new Cell(3, 152, 58, "discharge"));
                slots.add(new Cell(2, 8, 58, "scanner"));
                slots.add(new Cell(1, 8, 40, "pipe"));
                slots.add(new Cell(0, 8, 22, "drill"));
                slots.add(new Cell(4, 152, 22, "upgrade"));
            }
            case ADVANCED_MINER -> {
                slots.add(new Cell(3, 8, 80, "discharge"));
                slots.add(new Cell(2, 8, 26, "scanner"));
            }
            case PUMP -> {
                slots.add(new Cell(0, 99, 17, "input"));
                slots.add(new Cell(1, 132, 34, "output"));
                slots.add(new Cell(3, 8, 44, "discharge"));
            }
        }
        if (kind != MINER) for (int i = 0; i < 4; i++)
            slots.add(new Cell(4+i, 152, (kind == PUMP ? 8 : 26) + 18*i, "upgrade"));
        if (kind != PUMP) for (int i = 0; i < 15; i++)
            slots.add(new Cell(9+i, (kind == MINER ? 44 : 36) + i%5*18,
                    (kind == MINER ? 22 : 44) + i/5*18, kind == MINER ? "buffer" : "filter"));
        return new MiningLayout(kind, kind == ADVANCED_MINER ? 203 : 166, List.copyOf(slots), upgrades);
    }

    public int inventoryY() { return height - 82; }
    public boolean playerFirst() { return kind != PUMP; }
    public boolean acceptsUpgrade(String item) {
        return item.startsWith("ic2:") && upgrades.contains(item.substring(4));
    }
    public int boltX() { return kind == MINER ? 155 : 12; }
    public int boltY() { return switch (kind) { case MINER -> 41; case ADVANCED_MINER -> 55; case PUMP -> 28; }; }
    public boolean canPress(int event, boolean active) {
        return kind == ADVANCED_MINER && (event == 0 || (event == 1 || event == 2) && !active);
    }
}
