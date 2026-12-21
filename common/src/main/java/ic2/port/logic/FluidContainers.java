package ic2.port.logic;

import ic2.port.fluids.FluidKind;
import java.util.HashMap;
import java.util.Map;

/** Each supported fluid container holds exactly 1000 mB. */
public final class FluidContainers {
    public static final Map<String, String> CELLS;
    static {
        var containers = new HashMap<String, String>();
        containers.put("ic2:water_cell", "minecraft:water");
        containers.put("ic2:lava_cell", "minecraft:lava");
        containers.put("minecraft:water_bucket", "minecraft:water");
        containers.put("minecraft:lava_bucket", "minecraft:lava");
        for (var kind : FluidKind.values()) {
            containers.put(kind.cell(), kind.id());
            containers.put(kind.bucket(), kind.id());
        }
        CELLS = Map.copyOf(containers);
    }

    public static String fill(String empty, String fluid) {
        if (!empty.equals("minecraft:bucket") && !empty.equals("ic2:fluid_cell")) return "";
        boolean bucket = empty.equals("minecraft:bucket");
        for (var entry : CELLS.entrySet()) {
            if (entry.getValue().equals(fluid) && entry.getKey().endsWith("bucket") == bucket) return entry.getKey();
        }
        return "";
    }
    private FluidContainers() {}
}
