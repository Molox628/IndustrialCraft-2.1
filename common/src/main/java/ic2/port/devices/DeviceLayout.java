package ic2.port.devices;

import ic2.port.logic.Guidef;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

/** Inventory coordinates shared by the menus, renderers and legacy-coordinate tests. */
public record DeviceLayout(String name, int height, boolean playerFirst, List<Cell> cells,
                           Guidef.Layout guide, List<String> upgrades) {
    public static final String KILN = "coke_kiln", HATCH = "coke_kiln_hatch", GRATE = "coke_kiln_grate";
    public static final String ELECTROLYZER = "electrolyzer", MAGNETIZER = "magnetizer";
    public static final String LEGACY_CELLS = "electrolyzer_with_legacy_cells";
    public static final String REACTOR_PORT = "reactor_fluid_port";
    public static final String EXCHANGER = "liquid_heat_exchanger";
    public static final String TRADE="trade_o_mat", TRADE_ADMIN="trade_o_mat_admin", TRADE_BUY="trade_o_mat_customer";
    public static final String ENERGY="energy_o_mat", ENERGY_BUY="energy_o_mat_customer";
    public static final String LOADER="chunk_loader";
    public static final String CHEST = "personal_chest", NUKE = "nuke";
    private static final Map<String,DeviceLayout> CACHE = new ConcurrentHashMap<>();

    public enum Field {
        EU, CAPACITY, TIER, PROGRESS, DURATION, INPUT, OUTPUT, INPUT_FLUID, OUTPUT_FLUID, HEAT, MAX_HEAT,
        CHUNK_X, CHUNK_Z, MAP0, MAP1, MAP2, PRICE, STOCK, SALES, OFFER, PAID
    }
    public enum Role {
        INPUT, OUTPUT, RETURN, DISCHARGE, UPGRADE, BOOTS, CONDUCTOR, LEGACY, ALIAS, CHARGE, READONLY, TEMPLATE, PAYMENT
    }
    public record Cell(int slot,int x,int y,Role role) {
        public boolean acceptsInput() {
            return role != Role.READONLY && role != Role.OUTPUT && role != Role.RETURN && role != Role.LEGACY && role != Role.ALIAS;
        }
        public boolean dedicated() { return role == Role.DISCHARGE || role == Role.UPGRADE || role == Role.CONDUCTOR || role==Role.CHARGE || role==Role.PAYMENT; }
    }

    public boolean shop() { return name.startsWith(TRADE) || name.startsWith(ENERGY); }
    public int playerStart() { return playerFirst ? 0 : cells.size(); }
    public int machineStart() { return playerFirst ? 36 : 0; }
    public int canonical(int menuSlot) {
        int index=menuSlot-machineStart();
        if (index<0 || index>=cells.size() || cells.get(index).role()!=Role.ALIAS) return menuSlot;
        for (int i=0; i<index; i++) {
            if (cells.get(i).slot()==cells.get(index).slot() && cells.get(i).role()!=Role.ALIAS) return machineStart()+i;
        }
        throw new IllegalStateException("Missing shared device slot");
    }
    public static boolean supports(String name) {
        return switch (name) {
            case KILN,HATCH,GRATE,REACTOR_PORT,ELECTROLYZER,LEGACY_CELLS,MAGNETIZER,EXCHANGER,CHEST,NUKE,LOADER,TRADE,TRADE_ADMIN,TRADE_BUY,ENERGY,ENERGY_BUY -> true;
            default -> false;
        };
    }
    public static DeviceLayout of(String name) { return CACHE.computeIfAbsent(name,DeviceLayout::load); }
    public boolean upgrade(String id) {
        return id.startsWith("ic2:") && upgrades.contains(id.substring(4));
    }

    private static DeviceLayout load(String name) {
        var cells = new ArrayList<Cell>();
        List<String> upgrades = List.of();
        Guidef.Layout guide = null;
        int height = 166;
        switch (name) {
            case KILN,HATCH,GRATE,REACTOR_PORT,CHEST,NUKE -> {
                if (name.equals(REACTOR_PORT)) upgrades = List.of("fluid_ejector_upgrade","fluid_pulling_upgrade");
                guide = Guidef.load(name,switch (name) {
                    case REACTOR_PORT -> Map.of("upgrade",new int[]{0});
                    case KILN -> Map.of("output",new int[]{1});
                    case HATCH -> Map.of("inventory",new int[]{0});
                    case CHEST -> Map.of("content",IntStream.range(0,54).toArray());
                    case NUKE -> Map.of("insideSlot",new int[]{1},"outsideSlot",new int[]{0});
                    default -> Map.of();
                });
                height = guide.height();
                boolean hasOutside = false;
                for (var slot : guide.slots()) {
                    Role role = slot.group().equals("output") ? Role.OUTPUT : Role.INPUT;
                    if (slot.group().equals("upgrade")) role = Role.UPGRADE;
                    if (slot.group().equals("outsideSlot")) {
                        // Eight positions on the old panel refer to one physical stack.
                        if (hasOutside) role = Role.ALIAS;
                        hasOutside = true;
                    }
                    cells.add(new Cell(slot.index(),slot.x(),slot.y(),role));
                }
            }
            case ELECTROLYZER, LEGACY_CELLS, MAGNETIZER -> {
                boolean magnet = name.equals(MAGNETIZER);
                upgrades = magnet ? List.of("overclocker_upgrade","transformer_upgrade","energy_storage_upgrade",
                        "redstone_inverter_upgrade") : List.of("fluid_pulling_upgrade");
                cells.add(new Cell(3,8,magnet ? 44 : 62,Role.DISCHARGE));
                for (int i=0; i<4; i++) cells.add(new Cell(5+i,152,8+18*i,Role.UPGRADE));
                if (magnet) cells.add(new Cell(36,45,26,Role.BOOTS));
                if (name.equals(LEGACY_CELLS)) {
                    cells.add(new Cell(0,8,8,Role.LEGACY));
                    cells.add(new Cell(1,8,26,Role.LEGACY));
                }
            }
            case TRADE,TRADE_ADMIN,TRADE_BUY -> {
                boolean customer=name.equals(TRADE_BUY);
                Role template=customer ? Role.READONLY : Role.TEMPLATE;
                cells.add(new Cell(0,50,19,template));
                cells.add(new Cell(1,50,customer ? 38 : 53,template));
                cells.add(new Cell(2,customer ? 143 : 80,customer ? 17 : 19,Role.PAYMENT));
                cells.add(new Cell(3,customer ? 143 : 80,53,Role.OUTPUT));
            }
            case ENERGY,ENERGY_BUY -> {
                boolean customer=name.equals(ENERGY_BUY);
                upgrades=List.of("transformer_upgrade","energy_storage_upgrade");
                cells.add(new Cell(0,customer ? 50 : 24,17,customer ? Role.READONLY : Role.TEMPLATE));
                if (!customer) cells.add(new Cell(5,24,53,Role.UPGRADE));
                cells.add(new Cell(1,customer ? 143 : 60,17,Role.PAYMENT));
                cells.add(new Cell(2,customer ? 143 : 60,53,Role.CHARGE));
            }
            case LOADER -> {
                height=250;
                upgrades=List.of("transformer_upgrade","energy_storage_upgrade","ejector_upgrade",
                        "advanced_ejector_upgrade","pulling_upgrade","advanced_pulling_upgrade");
                cells.add(new Cell(3,8,143,Role.DISCHARGE));
                for (int i=0; i<4; i++) cells.add(new Cell(5+i,8,44+i*18,Role.UPGRADE));
            }
            case EXCHANGER -> {
                height = 204;
                upgrades = List.of("ejector_upgrade","pulling_upgrade","advanced_ejector_upgrade",
                        "advanced_pulling_upgrade","fluid_pulling_upgrade","fluid_ejector_upgrade");
                cells.add(new Cell(10,8,103,Role.INPUT));
                cells.add(new Cell(13,152,103,Role.OUTPUT));
                cells.add(new Cell(12,134,103,Role.INPUT));
                cells.add(new Cell(11,26,103,Role.RETURN));
                for (int i=0; i<3; i++) cells.add(new Cell(14+i,62+i*18,103,Role.UPGRADE));
                for (int i=0; i<10; i++) cells.add(new Cell(i,46+17*(i%5),50+22*(i/5),Role.CONDUCTOR));
            }
            default -> throw new IllegalArgumentException("Unknown IC2 device " + name);
        }
        return new DeviceLayout(name.equals(LEGACY_CELLS) ? ELECTROLYZER : name,height,guide==null,
                List.copyOf(cells),guide,upgrades);
    }
}
