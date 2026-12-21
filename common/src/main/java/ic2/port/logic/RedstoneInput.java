package ic2.port.logic;

/** The old upgrade inventory installs one modifier per occupied slot, regardless of stack size. */
public final class RedstoneInput {
    public static final String INVERTER = "ic2:redstone_inverter_upgrade";

    public static int apply(int level, int slots) {
        if (level < 0 || level > 15 || slots < 0) throw new IllegalArgumentException();
        return (slots & 1) == 0 ? level : 15 - level;
    }

    private RedstoneInput() {}
}
