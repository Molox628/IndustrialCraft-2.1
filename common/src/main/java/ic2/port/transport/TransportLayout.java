package ic2.port.transport;

import java.util.ArrayList;
import java.util.List;

/** Slots use their real persistent inventory index, independently of their position within a menu. */
public record TransportLayout(String name, int width, int height, List<Cell> cells, boolean auxiliary) {
    public enum Role { PLAYER, STOCK, ITEM_MODULE, FLUID_MODULE, CELL_IN, CELL_OUT, RECOVERY }
    public record Cell(Role role, int index, int x, int y) {
        public boolean output() { return role == Role.CELL_OUT || role == Role.RECOVERY; }
        public boolean module() { return role == Role.ITEM_MODULE || role == Role.FLUID_MODULE; }
    }

    public static final int SMALL_STOCK = 9, SMALL_ACTIVE = 13, SMALL_SAVED = 58;

    public static TransportLayout of(String name, boolean auxiliary) {
        var cells = new ArrayList<Cell>();
        int w = 176, h = 166;
        if (auxiliary) {
            if (name.equals("item_buffer_2")) {
                h = 202;
                grid(cells, Role.RECOVERY, SMALL_ACTIVE, 45, 9, 8, 17);
            } else if (name.equals("tank") || name.endsWith("_tank")) {
                for (int i = 0; i < 4; i++)
                    cells.add(new Cell(i%2 == 0 ? Role.CELL_IN : Role.CELL_OUT, i, 44 + (i%2)*72, 19 + 30*(i/2)));
            } else throw new IllegalArgumentException("Unexpected auxiliary inventory " + name);
        } else if (name.equals("item_buffer")) {
            h = 232;
            player(cells, w, h);
            grid(cells, Role.STOCK, 24, 24, 4, 8, 18);
            grid(cells, Role.STOCK, 0, 24, 4, 98, 18);
            cells.add(new Cell(Role.ITEM_MODULE, 48, 35, 128));
            cells.add(new Cell(Role.ITEM_MODULE, 49, 125, 128));
        } else if (name.equals("item_buffer_2")) {
            grid(cells, Role.ITEM_MODULE, 9, 4, 1, 152, 8);
            grid(cells, Role.STOCK, 0, 9, 3, 62, 17);
        } else if (name.endsWith("_storage_box")) {
            int rows = switch (name) {
                case "wooden_storage_box" -> 3;
                case "bronze_storage_box", "iron_storage_box" -> 5;
                case "steel_storage_box", "iridium_storage_box" -> 7;
                default -> throw new IllegalArgumentException(name);
            };
            int columns = name.equals("iridium_storage_box") ? 18 : 9;
            if (columns == 18) w = 338;
            h = 112 + rows * 18;
            grid(cells, Role.STOCK, 0, rows*columns, columns, 8, 17);
        } else if (name.equals("tank")) grid(cells, Role.FLUID_MODULE, 4, 4, 1, 152, 8);
        else if (!name.endsWith("_tank")) throw new IllegalArgumentException(name);
        if (!name.equals("item_buffer")) player(cells,w,h);
        return new TransportLayout(name, w, h, List.copyOf(cells), auxiliary);
    }

    private static void player(List<Cell> cells, int width, int height) {
        grid(cells, Role.PLAYER, 9, 27, 9, (width-160)/2, height-82);
        grid(cells, Role.PLAYER, 0, 9, 9, (width-160)/2, height-24);
    }

    private static void grid(List<Cell> cells, Role role, int first, int count, int columns, int x, int y) {
        for (int i = 0; i < count; i++)
            cells.add(new Cell(role, first+i, x+i%columns*18, y+i/columns*18));
    }

    public static boolean preferred(int slot, boolean horizontal) {
        return slot >= 0 && slot < 48 && (slot < 24) == horizontal;
    }

    /** Pre-layout saves had 48 stock and 2 upgrade slots in the small buffer. */
    public static int migratedIndex(String name, int slot, boolean module) {
        if (name.equals("item_buffer")) return slot == 24 && module ? 48 : slot;
        if (!name.equals("item_buffer_2") || slot < 9) return slot;
        if ((slot == 48 || slot == 49) && module) return 9 + slot - 48;
        return slot + 4;
    }
}
