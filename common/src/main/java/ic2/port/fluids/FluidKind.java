package ic2.port.fluids;

import java.util.Locale;

/** BlocksItems.registerIC2fluid, in registration order. The RGB triple is for immersion fog. */
public enum FluidKind {
    UU_MATTER(3867955, 3000, 3000, 0, 300, false),
    CONSTRUCTION_FOAM(2105376, 10000, 50000, 0, 300, false),
    COOLANT(1333866, 1000, 3000, 0, 300, false),
    CREOSOTE(4012298, 10000, 50000, 0, 300, false),
    HOT_COOLANT(11872308, 1000, 3000, 0, 1200, false),
    PAHOEHOE_LAVA(8090732, 50000, 250000, 10, 1200, false),
    BIOMASS(3632933, 1000, 3000, 0, 300, false),
    BIOGAS(10983500, 1000, 3000, 0, 300, true),
    DISTILLED_WATER(4413173, 1000, 1000, 0, 300, false),
    SUPERHEATED_STEAM(13291985, -3000, 100, 0, 600, true),
    STEAM(12369084, -800, 300, 0, 420, true),
    HOT_WATER(4644607, 1000, 1000, 0, 350, false),
    WEED_EX(478996, 1000, 1000, 0, 300, false),
    AIR(14474460, 0, 500, 0, 300, true),
    HYDROGEN(14474460, 0, 500, 0, 300, true),
    OXYGEN(14474460, 0, 500, 0, 300, true),
    HEAVY_WATER(4413173, 1000, 1000, 0, 300, false),
    MILK(16579836, 1050, 1000, 0, 300, false);

    public final String path;
    public final int color, density, viscosity, light, temperature;
    public final boolean gas;

    FluidKind(int color, int density, int viscosity, int light, int temperature, boolean gas) {
        this.path = name().toLowerCase(Locale.ROOT);
        this.color = color;
        this.density = density;
        this.viscosity = viscosity;
        this.light = light;
        this.temperature = temperature;
        this.gas = gas;
    }

    public String id() { return "ic2:" + path; }
    public String cell() { return this == CONSTRUCTION_FOAM ? "ic2:cf_cell" : id() + "_cell"; }
    public String bucket() { return this == MILK ? "minecraft:milk_bucket" : id() + "_bucket"; }
    public String texture(boolean moving) {
        boolean separate = switch (this) {
            case AIR, BIOGAS, PAHOEHOE_LAVA, STEAM, SUPERHEATED_STEAM, WEED_EX, HYDROGEN, OXYGEN -> false;
            default -> true;
        };
        return "block/fluid/" + path + (moving && separate ? "_flow" : "_still");
    }
    public int tickDelay() { return viscosity / 200; }
    // Forge's BlockFluidBase used density, not the gas flag. Biogas has positive density.
    public boolean rises() { return density <= 0; }
    public boolean dispersesOnBlockPlacement() { return this == AIR || this == BIOGAS; }
    public boolean hardensAgainst(int kelvin) { return this == PAHOEHOE_LAVA && kelvin <= temperature / 4; }
    public float fogDensity() { return Math.min(2f, Math.abs(density) / 10000f); }
}
