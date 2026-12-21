package ic2.port.equipment;

/** Bit positions are Keyboard.Key ordinals in Experimental 2.8.222. */
enum ControlInput {
    ALT, BOOST, FORWARD, MODE, JUMP, SIDE_INVENTORY, HUD;

    static int pack(boolean alt, boolean boost, boolean forward, boolean mode,
                    boolean jump, boolean sideInventory, boolean hud) {
        return (alt ? 1 : 0) | (boost ? 2 : 0) | (forward ? 4 : 0) | (mode ? 8 : 0)
                | (jump ? 16 : 0) | (sideInventory ? 32 : 0) | (hud ? 64 : 0);
    }

    boolean down(int keys) { return (keys & (1 << ordinal())) != 0; }
    static boolean valid(int keys) { return keys >= 0 && keys <= 127; }

    enum Display {
        DISABLED, BASIC, EXTENDED, ADVANCED;
        private static final Display[] ALL = values();
        static Display of(int value) { return value >= 0 && value < ALL.length ? ALL[value] : DISABLED; }
        Display next() { return of(ordinal() + 1); }
    }

    /** The legacy timer is attached to the item. The activation tick counts as its first tick. */
    record Toggle(boolean changed, int remaining) {
        static Toggle tick(int remaining, boolean pressed) {
            if (remaining > 0) return new Toggle(false, Math.min(remaining, 10) - 1);
            return new Toggle(pressed, pressed ? 9 : 0);
        }
    }

    static int nextSpeedTicker(int count) {
        return count >= 9 ? 0 : Math.max(count, 0) + 1;
    }

    /** Only input and in-flight motion are transient player state. */
    static final class State {
        int keys;
        private int bootsTick;
        double jumpCharge;

        boolean helmet(boolean hudAllowed) {
            return ALT.down(keys) && (MODE.down(keys) || hudAllowed && HUD.down(keys));
        }

        boolean flight() {
            return JUMP.down(keys) && MODE.down(keys);
        }

        void tickBoots(int tick) {
            if (tick != bootsTick + 1) jumpCharge = 0;
            bootsTick = tick;
        }
    }
}
