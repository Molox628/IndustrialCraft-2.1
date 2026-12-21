package ic2.port.handheld;

import ic2.port.energy.Cable;
import java.util.Set;

/** ItemWrapper/IBoxable, HandHeldContainmentbox and the port's split metadata IDs. */
enum BoxRules {
    TOOLS(9), CONTAINMENT(12);

    final int size;
    BoxRules(int size) { this.size = size; }
    int x(int slot) { return this == TOOLS ? 8 + 18 * slot : 53 + 18 * (slot % 4); }
    int y(int slot) { return this == TOOLS ? 41 : 19 + 18 * (slot / 4); }

    private static final Set<String> NUCLEAR = Set.of(
            "uranium_pellet", "legacy_uranium_pellet", "mox_pellet", "legacy_mox_pellet", "rtg_pellet",
            "uranium_235", "uranium_238", "tiny_uranium_235", "tiny_uranium_238", "plutonium", "tiny_plutonium",
            "depleted_uranium", "depleted_dual_uranium", "depleted_quad_uranium",
            "depleted_mox", "depleted_dual_mox", "depleted_quad_mox", "re_enriched_uranium",
            "uranium_fuel_rod", "dual_uranium_fuel_rod", "quad_uranium_fuel_rod",
            "mox_fuel_rod", "dual_mox_fuel_rod", "quad_mox_fuel_rod");
    private static final Set<String> BOXABLE = Set.of(
            "wrench", "wrench_new", "electric_wrench", "treetap", "electric_treetap", "crowbar",
            "cutter", "forge_hammer", "foam_sprayer", "drill", "diamond_drill", "iridium_drill",
            "chainsaw", "electric_hoe", "mining_laser", "nano_saber", "scanner", "advanced_scanner",
            "wind_meter", "meter", "debug_item", "dynamite", "dynamite_sticky", "single_use_battery",
            "crop_stick", "painter");
    private static final Set<String> CHARGERS = Set.of("ic2:charging_re_battery", "ic2:advanced_charging_re_battery",
            "ic2:charging_energy_crystal", "ic2:charging_lapotron_crystal");

    static boolean charger(String id) { return CHARGERS.contains(id); }

    boolean accepts(String id, int batteryMode) {
        if (!id.startsWith("ic2:")) return false;
        String name = id.substring(4);
        if (this == CONTAINMENT) return NUCLEAR.contains(name);
        if (charger(id)) return batteryMode == 1;
        return BOXABLE.contains(name) || Cable.TYPES.containsKey(name) || name.startsWith("painter_")
                || name.startsWith("steel_pipe_") || name.startsWith("bronze_pipe_");
    }
}
