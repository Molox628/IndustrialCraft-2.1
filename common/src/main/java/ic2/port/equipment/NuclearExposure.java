package ic2.port.equipment;

/** NuclearResourceType and ItemReactorUranium.onUpdate. Duration is in seconds per item type,
 * independent of the number in a stack. The ordinary pellet IDs correspond to nuclear@0 and @4. */
public enum NuclearExposure {
    URANIUM(60,100), FISSILE(150,100), URANIUM_238(10,90), MOX(300,100), RTG(2,90),
    ROD(10,100), NEAR_DEPLETED(15,100), RE_ENRICHED(30,100);

    public final int ticks, amplifier;
    NuclearExposure(int seconds, int amplifier) {
        ticks = seconds * 20;
        this.amplifier = amplifier;
    }

    public static NuclearExposure of(String item) {
        return switch (item) {
            case "uranium_pellet", "legacy_uranium_pellet" -> URANIUM;
            case "uranium_235", "tiny_uranium_235", "plutonium", "tiny_plutonium" -> FISSILE;
            case "uranium_238", "tiny_uranium_238" -> URANIUM_238;
            case "mox_pellet", "legacy_mox_pellet" -> MOX;
            case "rtg_pellet" -> RTG;
            case "uranium_fuel_rod", "dual_uranium_fuel_rod", "quad_uranium_fuel_rod",
                    "mox_fuel_rod", "dual_mox_fuel_rod", "quad_mox_fuel_rod",
                    "depleted_uranium", "depleted_dual_uranium", "depleted_quad_uranium",
                    "depleted_mox", "depleted_dual_mox", "depleted_quad_mox" -> ROD;
            // Classic-only names, kept separate from the 17 Experimental material IDs.
            case "near_depleted_uranium" -> NEAR_DEPLETED;
            case "re_enriched_uranium" -> RE_ENRICHED;
            default -> null;
        };
    }
}
