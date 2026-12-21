package ic2.port.equipment;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.Map;

/** The 1.12.2 Forge armour pass. The separate fall event runs before the damage source. */
public final class SuitProtection {
    public record Hit(float rawRemaining, Map<Gear, Integer> drain, Map<Gear.Slot, Integer> wear) {
        // Forge can over-absorb a hit during normalisation. EntityPlayer discards non-positive damage.
        public float remaining() { return Math.max(0, rawRemaining); }
    }
    public record Fall(boolean cancelled, int eu, int wear) {}
    private static final Fall LAND = new Fall(false, 0, 0);

    public static Fall cushion(double distance, Gear boots, int charge, int rubberDurability) {
        if (!Double.isFinite(distance) || distance < 0) return LAND;
        int blocks = (int)distance;
        if (rubberDurability > 0) {
            int wear = (blocks - 2) / 2;
            return blocks < 11 && wear >= 0 && wear <= rubberDurability ? new Fall(true, 0, wear) : LAND;
        }
        if (boots != Gear.QUANTUM_BOOTS && (boots != Gear.NANO_BOOTS || blocks >= 11)) return LAND;
        long cost = (long)Math.max(0, blocks - (boots == Gear.QUANTUM_BOOTS ? 10 : 3)) * boots.cost;
        return cost <= charge ? new Fall(true, (int)cost, 0) : LAND;
    }

    public static Hit apply(float damage, boolean fall, boolean bypass, Map<Gear, Integer> charge) {
        return apply(damage, fall || bypass, false, charge, Map.of());
    }

    /** sealedSource marks heat/electric shock on a complete suit, after bypass checks. */
    public static Hit apply(float damage, boolean bypass, boolean sealedSource,
                            Map<Gear, Integer> charge, Map<Gear.Slot, Integer> hazmat) {
        if (!(damage > 0) || !Float.isFinite(damage) || bypass)
            return new Hit(damage, Map.of(), Map.of());
        if (sealedSource && hazmat.containsKey(Gear.Slot.HEAD)) return new Hit(0, Map.of(), Map.of());

        var drain = new EnumMap<Gear, Integer>(Gear.class);
        var wear = new EnumMap<Gear.Slot, Integer>(Gear.Slot.class);
        // Priority 8 precedes priority 0. Nano armour and rubber pieces share the latter hit.
        double rest = pass(damage, 4, charge, drain);
        // ItemArmorHazmat.damageArmor rechecks the seal after quantum pieces have paid.
        if (sealedSource && !hazmat.isEmpty()) {
            for (var cost : drain.entrySet()) {
                if (cost.getValue() >= charge.get(cost.getKey())) {
                    sealedSource = false;
                    break;
                }
            }
        }
        double remaining = pass(rest, 3, charge, drain);
        for (var piece : hazmat.entrySet()) {
            double absorbed = Math.min(rest * .05, (piece.getValue() + 2) / 2 * 25.0);
            remaining -= absorbed;
            if (!sealedSource && absorbed > 0) wear.put(piece.getKey(), 2 * Math.max(1, (int)absorbed));
        }
        return new Hit(Math.abs(remaining) < 1e-8 ? 0 : (float)remaining, drain, wear);
    }

    private record Layer(Gear piece, int eu, double ratio, int cap) {}

    private static double pass(double damage, int tier, Map<Gear, Integer> available, Map<Gear, Integer> drain) {
        if (damage <= 0 || available.isEmpty()) return damage;
        var layers = new ArrayList<Layer>(4);
        double sum = 0;
        for (var entry : available.entrySet()) {
            Gear piece = entry.getKey();
            if (!piece.suit() || piece.tier() != tier || entry.getValue() <= 0) continue;
            double ratio = piece.protection();
            // IC2 uses a 25-fold limit. Forge 2859 applies that limit directly in health points.
            int cap = (int)(25.0 * entry.getValue() / piece.cost);
            if (cap > 0) {
                layers.add(new Layer(piece, entry.getValue(), ratio, cap));
                sum += ratio;
            }
        }
        // Only a complete quantum suit can exceed 100%. Lock capped pieces first and
        // renormalise the rest against the sum of the capped and yet unadjusted ratios.
        if (sum > 1) layers.sort(Comparator.comparingDouble(l -> l.cap / l.ratio));
        double total = 0;
        for (var layer : layers) {
            double ratio = layer.ratio / Math.max(1, sum);
            if (damage * ratio > layer.cap) {
                ratio = layer.cap / damage;
                sum += ratio - layer.ratio;
            }
            total += ratio;
            int units = Math.max(1, (int)(damage * ratio));
            drain.put(layer.piece, (int)Math.min(layer.eu, (long)units * layer.piece.cost));
        }
        return damage * (1 - total);
    }

    private SuitProtection() {}
}
