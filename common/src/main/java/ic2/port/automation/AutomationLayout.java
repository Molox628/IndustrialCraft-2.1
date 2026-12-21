package ic2.port.automation;

import java.util.ArrayList;
import java.util.List;
import static ic2.port.automation.Automation.*;

/** Physical indices stay stable for existing worlds. Filter samples belong to a separate virtual inventory. */
public record AutomationLayout(Automation kind, boolean recovery, int width, int height, List<Cell> cells) {
    public enum Role { PLAYER, SAMPLE, BATTERY, UPGRADE, INPUT, OUTPUT, RECOVERY }
    public record Cell(Role role, int slot, int x, int y) {
        public boolean physical() { return role != Role.PLAYER && role != Role.SAMPLE; }
        public boolean output() { return role == Role.OUTPUT || role == Role.RECOVERY; }
    }

    // Distinct from all valid per-machine events.
    public static final int PAGE = 63;
    private static final int[] RATE = {1000,100,10,1,-1000,-100,-10,-1};
    public static int rateDelta(int action) { return action >= 0 && action < RATE.length ? RATE[action] : 0; }
    public static int side(int column) {
        if (column < 0 || column >= 6) throw new IllegalArgumentException("Column");
        return (column+1)%6; // U, N, S, W, E, D
    }

    /** Legacy hologram clicks copy a count from the cursor or clear / halve a sample. */
    public static int sampleCount(int current, int cursor, boolean same, int limit, boolean right) {
        if (cursor <= 0) return right ? current / 2 : 0;
        // SlotHologramSlot replaces a different sample with the whole stack on either button.
        if (current > 0 && !same) return Math.min(limit,cursor);
        return Math.min(limit,(same ? current : 0) + (right ? 1 : cursor));
    }

    public static int[] retired(Automation kind) {
        return switch (kind) {
            case SORTING_MACHINE -> java.util.stream.IntStream.range(11,53).toArray();
            case BATCH_CRAFTER -> java.util.stream.IntStream.range(19,35).toArray();
            case FLUID_REGULATOR -> new int[]{2,3,4,5,6,7};
            case FLUID_DISTRIBUTOR, WEIGHTED_FLUID_DISTRIBUTOR -> new int[]{0,1,4,5,6,7,8};
            default -> new int[0];
        };
    }

    public static AutomationLayout of(Automation kind, boolean recovery) {
        int[] retired = recovery ? retired(kind) : null;
        if (recovery && retired.length == 0) throw new IllegalArgumentException("No retired slots");
        int width = kind == SORTING_MACHINE && !recovery ? 212 : 176;
        int height = recovery ? 112 + Math.max(3,Math.ceilDiv(retired.length,9))*18 : switch (kind) {
            case BATCH_CRAFTER -> 206;
            case SORTING_MACHINE -> 243;
            case FLUID_REGULATOR, FLUID_DISTRIBUTOR -> 184;
            default -> 211;
        };
        var slots = new ArrayList<Cell>();
        grid(slots,Role.PLAYER,9,27,9,8,height-82);
        grid(slots,Role.PLAYER,0,9,9,8,height-24);
        if (recovery) {
            for (int i = 0; i < retired.length; i++)
                slots.add(new Cell(Role.RECOVERY,retired[i],8+(i%9)*18,17+(i/9)*18));
        } else switch (kind) {
            case BATCH_CRAFTER -> {
                slots.add(new Cell(Role.BATTERY,kind.battery(),8,62));
                grid(slots,Role.SAMPLE,0,9,3,30,17);
                slots.add(new Cell(Role.OUTPUT,18,124,35));
                for (int i = 0; i < 9; i++) {
                    slots.add(new Cell(Role.INPUT,i,8+18*i,84));
                    slots.add(new Cell(Role.OUTPUT,9+i,8+18*i,102));
                }
                grid(slots,Role.UPGRADE,36,4,1,152,8);
            }
            case SORTING_MACHINE -> {
                slots.add(new Cell(Role.BATTERY,kind.battery(),188,219));
                grid(slots,Role.UPGRADE,54,3,1,188,161);
                grid(slots,Role.INPUT,0,11,11,8,141);
                for (int i = 0; i < 6; i++) grid(slots,Role.SAMPLE,7*i,7,7,80,19+20*i);
            }
            case FLUID_DISTRIBUTOR -> {
                slots.add(new Cell(Role.INPUT,2,9,54));
                slots.add(new Cell(Role.OUTPUT,3,9,72));
            }
            case WEIGHTED_FLUID_DISTRIBUTOR -> {
                slots.add(new Cell(Role.INPUT,2,8,108));
                slots.add(new Cell(Role.OUTPUT,3,152,108));
            }
            case WEIGHTED_ITEM_DISTRIBUTOR -> grid(slots,Role.INPUT,0,9,9,8,108);
            case FLUID_REGULATOR -> {
                slots.add(new Cell(Role.BATTERY,kind.battery(),8,57));
                slots.add(new Cell(Role.INPUT,0,58,53));
                slots.add(new Cell(Role.OUTPUT,1,58,71));
            }
        }
        return new AutomationLayout(kind,recovery,width,height,List.copyOf(slots));
    }

    private static void grid(List<Cell> slots, Role role, int first, int count, int columns, int x, int y) {
        for (int i = 0; i < count; i++) slots.add(new Cell(role,first+i,x+i%columns*18,y+i/columns*18));
    }
}
