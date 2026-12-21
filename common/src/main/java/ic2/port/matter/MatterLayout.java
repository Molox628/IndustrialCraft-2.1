package ic2.port.matter;

import java.util.ArrayList;
import java.util.List;

/** Original container coordinates, backed by the slots already stored in 26.4 worlds. */
public record MatterLayout(String name, int height, List<Cell> cells, List<Button> buttons) {
    public static final String GENERATOR = "matter_generator", STORAGE = "pattern_storage",
            SCANNER = "scanner_machine", REPLICATOR = "replicator", MASS = "mass_fabricator",
            BENCH = "uu_assembly_bench", RECOVERY = "matter_generator_old_battery";
    public static final int DURATION = 3300;
    public enum Scan { IDLE, SCANNING, COMPLETED, FAILED, NO_STORAGE, NO_ENERGY, TRANSFER_ERROR, ALREADY_RECORDED }
    public enum Field { EU, CAPACITY, TIER, TANK, SCRAP, PROGRESS, TARGET, MODE, INDEX, SIZE, ITEM, COUNT, COST, STATE, MASK }
    public enum Group { INPUT, OUTPUT, DISCHARGE, UPGRADE, DISK, CELL, GHOST, INGREDIENT, RETURN }
    public record Cell(int slot, int x, int y, Group group) {
        public boolean writable() { return group != Group.OUTPUT && group != Group.RETURN && group != Group.GHOST; }
    }
    public record Button(int event, int x, int y, int width, int height, String label) {}
    /** Only the dynamic mass fabricator builds the machine slots before the player's inventory. */
    public int playerStart() { return name.equals(MASS) ? cells.size() : 0; }
    public int machineStart() { return name.equals(MASS) ? 0 : 36; }
    public int machineSlot(int menuIndex) {
        int local=menuIndex-machineStart();
        return local>=0 && local<cells.size() ? local : -1;
    }
    public static int ingredient(int i) { return (i/3)*9+i%3; }
    public static int returned(int i) {
        return switch (i) {
            case 0 -> 4;
            case 1 -> 12;
            case 2,3,4,5 -> i+12;
            case 6,7,8 -> i+15;
            default -> throw new IndexOutOfBoundsException(i);
        };
    }

    public static MatterLayout of(String name) {
        int height = 166;
        var slots = new ArrayList<Cell>();
        var controls = new ArrayList<Button>();
        switch (name) {
            case GENERATOR, RECOVERY -> {
                slots.add(new Cell(0,72,40,Group.INPUT));
                slots.add(new Cell(1,125,59,Group.OUTPUT));
                slots.add(new Cell(2,125,23,Group.CELL));
                if (name.equals(RECOVERY)) slots.add(new Cell(3,72,61,Group.RETURN));
            }
            case MASS -> {
                slots.add(new Cell(0,115,62,Group.INPUT));
                slots.add(new Cell(1,115,23,Group.OUTPUT));
                slots.add(new Cell(3,80,62,Group.DISCHARGE));
            }
            case SCANNER -> {
                slots.add(new Cell(3,8,43,Group.DISCHARGE));
                slots.add(new Cell(0,55,35,Group.INPUT));
                slots.add(new Cell(2,152,65,Group.DISK));
                controls.add(new Button(0,102,49,12,12,"delete"));
                controls.add(new Button(1,143,49,24,12,"save"));
            }
            case STORAGE -> {
                slots.add(new Cell(2,18,20,Group.DISK));
                controls.add(new Button(0,7,19,9,18,"previous"));
                controls.add(new Button(1,36,19,9,18,"next"));
                controls.add(new Button(2,10,37,16,8,"export"));
                controls.add(new Button(3,26,37,16,8,"import"));
            }
            case REPLICATOR -> {
                height = 184;
                slots.add(new Cell(3,152,83,Group.DISCHARGE));
                slots.add(new Cell(1,90,59,Group.OUTPUT));
                slots.add(new Cell(0,8,27,Group.CELL));
                slots.add(new Cell(4,8,72,Group.RETURN));
                controls.add(new Button(0,80,16,9,18,"previous"));
                controls.add(new Button(1,109,16,9,18,"next"));
                controls.add(new Button(3,75,82,16,16,"stop"));
                controls.add(new Button(4,92,82,16,16,"single"));
                controls.add(new Button(5,109,82,16,16,"repeat"));
            }
            case BENCH -> {
                height = 206;
                slots.add(new Cell(3,8,62,Group.DISCHARGE));
                for (int i=0; i<9; i++) slots.add(new Cell(i,30+i%3*18,17+i/3*18,Group.GHOST));
                slots.add(new Cell(13,124,35,Group.OUTPUT));
                for (int i=0; i<9; i++) {
                    slots.add(new Cell(ingredient(i),8+i*18,84,Group.INGREDIENT));
                    slots.add(new Cell(returned(i),8+i*18,102,Group.RETURN));
                }
            }
            default -> throw new IllegalArgumentException("Unknown matter layout " + name);
        }
        if (!name.equals(SCANNER) && !name.equals(STORAGE))
            for (int i=0; i<4; i++) slots.add(new Cell(5+i,152,8+i*18,Group.UPGRADE));
        return new MatterLayout(name.equals(RECOVERY) ? GENERATOR : name,height,List.copyOf(slots),List.copyOf(controls));
    }

    public static List<String> upgrades(String name) {
        if (name.equals(SCANNER) || name.equals(STORAGE)) return List.of();
        var result = new ArrayList<>(List.of("transformer_upgrade","ejector_upgrade","pulling_upgrade",
                "advanced_ejector_upgrade","advanced_pulling_upgrade"));
        if (!name.equals(BENCH)) result.add("redstone_inverter_upgrade");
        if (name.equals(GENERATOR)) result.add("fluid_ejector_upgrade");
        if (name.equals(REPLICATOR)) {
            result.add("fluid_pulling_upgrade");
            result.add("overclocker_upgrade");
            result.add("energy_storage_upgrade");
        }
        return List.copyOf(result);
    }

    public static boolean enabled(String name, int event, int state, int mode, int patterns) {
        return switch (name) {
            case SCANNER -> (event == 0 || event == 1) && (state == Scan.COMPLETED.ordinal()
                    || state == Scan.TRANSFER_ERROR.ordinal() || event == 0 && state == Scan.FAILED.ordinal());
            case STORAGE -> event == 3 || patterns > 0 && event >= 0 && event <= 2;
            case REPLICATOR -> switch (event) {
                case 0,1 -> mode == 0 && patterns > 0;
                case 3 -> mode != 0;
                case 4,5 -> patterns > 0;
                default -> false;
            };
            default -> false;
        };
    }

    public static int select(int index,int count,int event) {
        return count <= 0 ? 0 : Math.floorMod(index + (event == 0 ? -1 : 1), count);
    }
}
