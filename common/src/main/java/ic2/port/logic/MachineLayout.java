package ic2.port.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Visual order is independent of inventory indices in the chunk save. */
public record MachineLayout(int height, int inventoryX, int inventoryY, boolean inventoryTitle,
                            List<Cell> cells, List<Guidef.Widget> widgets, int armorSlots) {
    public record Cell(int slot, int x, int y, String group, String style) {
        Cell(int slot, int x, int y, String group) { this(slot, x, y, group, ""); }
        public boolean large() { return "large".equals(style); }
        public boolean output() { return group.equals("output") || group.equals("cell") || group.equals("cellOutput")
                || group.equals("recovery"); }
        public int limit() { return group.equals("coil") ? 1 : 64; }
        public boolean dedicated() { return !group.equals("input") && !output(); }
    }

    public static final int SIZE = 11;
    public static final String BLAST_RECOVERY = "blast_furnace_legacy_slots";
    public static final String COMPRESSOR_RECOVERY = "compressor_legacy_slots";
    private static final Map<String, MachineLayout> CACHE = new ConcurrentHashMap<>();

    public static MachineLayout of(String machine) {
        return CACHE.computeIfAbsent(machine, MachineLayout::load);
    }

    private static MachineLayout load(String name) {
        var slots = new ArrayList<Cell>();
        switch (name) {
            case COMPRESSOR_RECOVERY -> {
                // 26.4.4 returned empty water containers in a secondary output. Never hide those items.
                var normal = load("compressor");
                slots.addAll(normal.cells());
                slots.add(new Cell(6,27,53,"cellOutput"));
                return new MachineLayout(normal.height(),normal.inventoryX(),normal.inventoryY(),
                        normal.inventoryTitle(),List.copyOf(slots),normal.widgets(),0);
            }
            case BLAST_RECOVERY -> {
                // 26.4.4 had four upgrade sockets. Keep the old lower pair accessible for withdrawal.
                var normal = load("blast_furnace");
                slots.addAll(normal.cells());
                slots.add(new Cell(9,152,44,"recovery"));
                slots.add(new Cell(10,152,62,"recovery"));
                return new MachineLayout(normal.height(),normal.inventoryX(),normal.inventoryY(),
                        normal.inventoryTitle(),List.copyOf(slots),normal.widgets(),0);
            }
            case "fluid_bottler" -> {
                slots.add(new Cell(4,8,53,"discharge"));
                slots.add(new Cell(1,117,53,"output"));
                for (int i=0; i<4; i++) slots.add(new Cell(5+i,152,26+18*i,"upgrade"));
                slots.add(new Cell(0,44,35,"drainInput"));
                slots.add(new Cell(2,44,72,"fillInput"));
                return new MachineLayout(184,8,102,false,List.copyOf(slots),List.of(),0);
            }
            case "batbox" -> {
                slots.add(new Cell(0,56,17,"charge"));
                slots.add(new Cell(1,56,53,"discharge"));
                return new MachineLayout(196,8,114,false,List.copyOf(slots),List.of(),4);
            }
            case "canner" -> {
                slots.add(new Cell(3,8,80,"discharge"));
                slots.add(new Cell(0,80,44,"input"));
                slots.add(new Cell(1,119,17,"output"));
                for (int i=0; i<4; i++) slots.add(new Cell(7+i,152,26+18*i,"upgrade"));
                slots.add(new Cell(2,41,17,"canInput"));
                return new MachineLayout(184,8,102,false,List.copyOf(slots),List.of(),0);
            }
            case "electric_heat_generator" -> {
                for (int i=0; i<10; i++) slots.add(new Cell(i<3 ? i : i+1,44+18*(i%5),27+18*(i/5),"coil"));
                slots.add(new Cell(3,8,62,"discharge"));
                return new MachineLayout(166,8,84,false,List.copyOf(slots),List.of(),0);
            }
        }

        var groups = new HashMap<String,int[]>();
        groups.put("input", new int[]{0});
        groups.put("output", switch (name) {
            case "ore_washing_plant","centrifuge" -> new int[]{1,4,5};
            case "blast_furnace" -> new int[]{1,4};
            default -> new int[]{1};
        });
        groups.put("upgrade", switch (name) {
            case "solid_canner" -> new int[]{5,6,7,8};
            case "induction_furnace" -> new int[]{5,6};
            case "blast_furnace" -> new int[]{7,8};
            default -> new int[]{7,8,9,10};
        });
        groups.put("discharge", new int[]{MachineProcessor.supports(name) ? 4 : 3});
        groups.put("canInput",new int[]{2});
        groups.put("inputA",new int[]{0});
        groups.put("inputB",new int[]{2});
        groups.put("outputA",new int[]{1});
        groups.put("outputB",new int[]{3});
        groups.put("charge", new int[]{1});
        groups.put("fuel", new int[]{name.equals("generator") ? 0 : 2});
        for (String key : List.of("fluid","cellInput","cutterInputSlot")) groups.put(key, new int[]{2});
        for (String key : List.of("cell","cellOutput")) groups.put(key, new int[]{6});
        var def = Guidef.load(name, groups);
        if (def.width() != 176) throw new IllegalStateException("Unexpected IC2 machine width");
        for (var slot : def.slots()) {
            String group = switch (slot.group()) {
                case "inputA","inputB" -> "input";
                case "outputA","outputB" -> "output";
                default -> slot.group();
            };
            slots.add(new Cell(slot.index(),slot.x(),slot.y(),group,slot.style()));
        }
        if (name.equals("metal_former")) slots.sort(java.util.Comparator.comparing(c -> !c.group().equals("discharge")));
        return new MachineLayout(def.height(),def.inventoryX(),def.inventoryY(),def.inventoryTitle(),
                List.copyOf(slots),def.widgets(),0);
    }

    /** Hand-written IC² menus added the player before the machine. XML menus use the opposite order. */
    public static boolean playerFirst(String name) {
        return switch(name) {
            case "canner","metal_former","batbox","electric_heat_generator","fluid_bottler" -> true;
            default -> false;
        };
    }

    /** Prefer a dedicated battery, tool or upgrade socket over a general input (notably the Recycler). */
    public List<Integer> machineTargets() {
        var indices = new ArrayList<Integer>();
        for (boolean dedicated : new boolean[]{true,false}) {
            for (int i = 0; i < cells.size(); i++) {
                var cell = cells.get(i);
                if (!cell.output() && cell.dedicated() == dedicated) indices.add(i);
            }
        }
        return List.copyOf(indices);
    }
}
