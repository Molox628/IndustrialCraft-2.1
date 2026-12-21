package ic2.port.reactor;

/**
 * The block saves six rows of nine fixed indices, regardless of the installed chambers.
 * A change in width only changes which slots are active. It never moves a stack.
 */
public final class ReactorLayout {
    public static final int STRIDE = 9, GRID = STRIDE * Reactor.ROWS;
    public static final int COLD_INPUT = GRID, EMPTY_INPUT = GRID+1, EMPTY_OUTPUT = GRID+2, HOT_OUTPUT = GRID+3;
    public static final int SIZE = GRID+4;
    private static final int FLUID = 16;

    public static int shape(int chambers, boolean fluid) {
        if (chambers < 0 || chambers > 6) throw new IllegalArgumentException("Invalid chamber count");
        return 3+chambers | (fluid && chambers == 6 ? FLUID : 0);
    }

    public static int columns(int shape) { return Math.clamp(shape & 15, 3, STRIDE); }
    public static boolean fluid(int shape) { return (shape & FLUID) != 0 && columns(shape) == STRIDE; }

    /** GuiNuclearReactor asks the tile for a ratio before converting it to a percent. */
    public static double heatPercent(int heat, int maximum) {
        return maximum == 0 ? 0.0 : (double)heat / maximum * 100.0;
    }

    /** InvSlotReactor packs the active columns for automation. Saves still use nine columns. */
    public static int exposedSize(int shape) { return columns(shape) * Reactor.ROWS + SIZE - GRID; }
    public static int physical(int shape, int exposed) {
        if (exposed < 0 || exposed >= exposedSize(shape)) return -1;
        int width = columns(shape);
        if (exposed >= width * Reactor.ROWS) return GRID + exposed - width * Reactor.ROWS;
        return exposed / width * STRIDE + exposed % width;
    }

    public static boolean active(int shape, int slot) {
        return slot >= 0 && slot < SIZE && (slot >= GRID || slot % STRIDE < columns(shape));
    }

    public static boolean accepts(int shape, int slot, ReactorPart part, int wear) {
        return active(shape,slot) && slot < GRID && part.active() && wear >= 0 && wear <= part.capacity
                && !(fluid(shape) && part.kind == ReactorPart.Kind.CELL && wear > 0);
    }

    public static int x(int slot) {
        return slot < GRID ? 26 + (slot % STRIDE)*18 : slot == COLD_INPUT || slot == EMPTY_OUTPUT ? 8 : 188;
    }
    public static int y(int slot) {
        return slot < GRID ? 25 + (slot / STRIDE)*18 : slot < EMPTY_OUTPUT ? 25 : 115;
    }

    private ReactorLayout() {}
}
