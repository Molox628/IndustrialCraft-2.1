package ic2.port.energy;

import ic2.api.energy.EnergyNode;
import ic2.api.energy.Side;

/** The three Experimental power GUIs. Only the two managed slots belong to a block. */
public enum StorageLayout {
    CESU(PowerUnit.Kind.CESU), MFE(PowerUnit.Kind.MFE), MFSU(PowerUnit.Kind.MFSU),
    LV_TRANSFORMER(PowerUnit.Kind.LV_TRANSFORMER), MV_TRANSFORMER(PowerUnit.Kind.MV_TRANSFORMER),
    HV_TRANSFORMER(PowerUnit.Kind.HV_TRANSFORMER), EV_TRANSFORMER(PowerUnit.Kind.EV_TRANSFORMER),
    CHARGEPAD_BATBOX(1, 40_000), CHARGEPAD_CESU(2, 300_000),
    CHARGEPAD_MFE(3, 4_000_000), CHARGEPAD_MFSU(4, 40_000_000);

    public final int tier, capacity, height;
    public final boolean transformer, pad;

    StorageLayout(PowerUnit.Kind kind) {
        tier = kind.tier;
        capacity = kind.capacity;
        transformer = kind.transformer;
        pad = false;
        height = transformer ? 219 : 196;
    }

    StorageLayout(int tier, int capacity) {
        this.tier = tier;
        this.capacity = capacity;
        transformer = false;
        pad = true;
        height = 161;
    }

    public int sockets() { return transformer ? 0 : 2; }
    public int armorSlots() { return transformer || pad ? 0 : 4; }
    public int packet() { return EnergyNode.packetSize(tier); }

    /** Cells are in network order, including player slots. An index is local to its owner. */
    public enum Owner { PLAYER, ARMOR, UNIT }
    public record Cell(Owner owner, int index, int x, int y) {}
    public int slots() { return 36 + armorSlots() + sockets(); }
    public Cell cell(int index) {
        if (index < 0 || index >= slots()) throw new IndexOutOfBoundsException(index);
        if (index < 36) {
            int row = index / 9;
            return new Cell(Owner.PLAYER, (index + 9) % 36, 8 + 18 * (index % 9),
                    height - 82 + (row == 3 ? 58 : 18 * row));
        }
        if (index < 36 + armorSlots()) return new Cell(Owner.ARMOR, index, 8 + (index - 36) * 18, 84);
        int socket = index - 36 - armorSlots();
        return new Cell(Owner.UNIT, socket, 56, 17 + socket * 36);
    }

    /** Invalid button numbers never turn into a different action. */
    public int requestedMode(int mode, int button) {
        if (transformer) return button >= 0 && button < 3 ? button : -1;
        return button == 0 ? (mode + 1) % (pad ? 2 : 7) : -1;
    }

    public String modeKey(int mode) {
        return (transformer ? "ic2.transformer.mode." : pad ? "ic2.chargepad.mode." : "ic2.storage.mode.") + mode;
    }

    public static int join(int low, int high) { return (low & 65535) | high << 16; }

    public static boolean padSignal(int mode, boolean active) {
        return mode == 0 && active || mode == 1 && !active;
    }

    public static boolean padAccepts(Side front, Side side) {
        return side != Side.UP && side != front;
    }

    /** 1.12 InvSlot preferred sides are priorities, not exclusive access restrictions. */
    public static int preferredSocket(Side side) { return side == Side.UP ? 0 : side == Side.DOWN ? 1 : -1; }
    public static boolean socketReachable(int slot, int preferred, boolean otherHasPriority) {
        return (slot == 0 || slot == 1) && (preferred < 0 || slot == preferred || !otherHasPriority);
    }

    public static int padOffer(int tier, int eu) {
        return Math.clamp(eu, 0, 2 * EnergyNode.packetSize(tier));
    }
}
