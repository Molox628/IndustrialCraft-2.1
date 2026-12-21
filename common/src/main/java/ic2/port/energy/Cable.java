package ic2.port.energy;

import ic2.api.energy.EnergyNode;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** CableType and TileEntityCable parameters. Resistances are in thousandths of one EU. */
public record Cable(Material material, int insulation, Paint color) implements EnergyNode {
    public enum Material {
        TIN(1, 200, 32, 4), COPPER(1, 200, 128, 4), GOLD(2, 400, 512, 3),
        IRON(3, 800, 2048, 6), GLASS(0, 25, 8192, 4),
        DETECTOR(0, 500, 8192, 8), SPLITTER(0, 500, 8192, 8);

        public final int maxInsulation, loss, capacity, thickness;
        Material(int maxInsulation, int loss, int capacity, int thickness) {
            this.maxInsulation = maxInsulation;
            this.loss = loss;
            this.capacity = capacity;
            this.thickness = thickness;
        }
    }

    public static final Map<String, Cable> TYPES;
    static {
        var types = new LinkedHashMap<String, Cable>();
        for (Material m : Material.values()) {
            for (int layers = 0; layers <= m.maxInsulation; layers++) {
                Cable cable = new Cable(m, layers);
                types.put(cable.id(), cable);
            }
        }
        TYPES = java.util.Collections.unmodifiableMap(types);
    }

    public Cable(Material material, int insulation) {
        this(material, insulation, Paint.BLACK);
    }

    public Cable {
        if (insulation < 0 || insulation > material.maxInsulation)
            throw new IllegalArgumentException("Bad insulation for " + material);
        if (color == null || (color != Paint.BLACK && insulation == 0 && material != Material.GLASS))
            throw new IllegalArgumentException("Bad paint for " + material);
    }

    public boolean paintable() {
        return insulation > 0 || material == Material.GLASS;
    }

    public Cable recolor(Paint next) {
        return color == next || !paintable() ? this : new Cable(material, insulation, next);
    }

    public Cable withInsulation(int layers) {
        return new Cable(material, layers).recolor(color);
    }

    public String id() {
        String prefix = switch (insulation) {
            case 0 -> "";
            case 1 -> "insulated_";
            case 2 -> "double_insulated_";
            case 3 -> "triple_insulated_";
            default -> throw new AssertionError(insulation);
        };
        return prefix + material.name().toLowerCase(Locale.ROOT) + "_cable";
    }

    public int absorption() {
        if (material.maxInsulation == 0) return Integer.MAX_VALUE;
        return EnergyNode.packetSize(insulation + (material == Material.TIN ? 0 : 1));
    }
}
