package ic2.port.reactor;

import java.util.Locale;

/** Component parameters from IC2 2.8.222 BlocksItems. Damage is either heat, wear or breeding progress. */
public enum ReactorPart {
    HEAT_STORAGE(Kind.CELL, 10000),
    TRI_HEAT_STORAGE(Kind.CELL, 30000),
    HEX_HEAT_STORAGE(Kind.CELL, 60000),
    PLATING(Kind.PLATE, 0, 1000, 95),
    HEAT_PLATING(Kind.PLATE, 0, 2000, 99),
    CONTAINMENT_PLATING(Kind.PLATE, 0, 500, 90),
    HEAT_EXCHANGER(Kind.EXCHANGER, 2500, 12, 4),
    REACTOR_HEAT_EXCHANGER(Kind.EXCHANGER, 5000, 0, 72),
    COMPONENT_HEAT_EXCHANGER(Kind.EXCHANGER, 5000, 36, 0),
    ADVANCED_HEAT_EXCHANGER(Kind.EXCHANGER, 10000, 24, 8),
    HEAT_VENT(Kind.VENT, 1000, 6, 0),
    REACTOR_HEAT_VENT(Kind.VENT, 1000, 5, 5),
    OVERCLOCKED_HEAT_VENT(Kind.VENT, 1000, 20, 36),
    ADVANCED_HEAT_VENT(Kind.VENT, 1000, 12, 0),
    COMPONENT_HEAT_VENT(Kind.SPREAD, 0, 4, 0),
    NEUTRON_REFLECTOR(Kind.REFLECTOR, 30000),
    THICK_NEUTRON_REFLECTOR(Kind.REFLECTOR, 120000),
    IRIDIUM_REFLECTOR(Kind.REFLECTOR, 0),
    RSH_CONDENSATOR(Kind.CONDENSATOR, 20000),
    LZH_CONDENSATOR(Kind.CONDENSATOR, 100000),
    HEATPACK(Kind.PACK, 0),
    URANIUM_FUEL_ROD(Kind.URANIUM, 20000, 1, 0),
    DUAL_URANIUM_FUEL_ROD(Kind.URANIUM, 20000, 2, 0),
    QUAD_URANIUM_FUEL_ROD(Kind.URANIUM, 20000, 4, 0),
    MOX_FUEL_ROD(Kind.MOX, 10000, 1, 0),
    DUAL_MOX_FUEL_ROD(Kind.MOX, 10000, 2, 0),
    QUAD_MOX_FUEL_ROD(Kind.MOX, 10000, 4, 0),
    LITHIUM_FUEL_ROD(Kind.BREEDER, 10000),
    DEPLETED_ISOTOPE_FUEL_ROD(Kind.BREEDER, 10000),
    DEPLETED_URANIUM(Kind.PRODUCT, 0),
    DEPLETED_DUAL_URANIUM(Kind.PRODUCT, 0),
    DEPLETED_QUAD_URANIUM(Kind.PRODUCT, 0),
    DEPLETED_MOX(Kind.PRODUCT, 0),
    DEPLETED_DUAL_MOX(Kind.PRODUCT, 0),
    DEPLETED_QUAD_MOX(Kind.PRODUCT, 0),
    TRITIUM_FUEL_ROD(Kind.PRODUCT, 0),
    RE_ENRICHED_URANIUM(Kind.PRODUCT, 0);

    public enum Kind { CELL, PLATE, EXCHANGER, VENT, SPREAD, REFLECTOR, CONDENSATOR, PACK, URANIUM, MOX, BREEDER, PRODUCT }

    public final Kind kind;
    public final int capacity;
    // Per-kind ratings: fuel cells, side transfer and hull transfer, or plating bonus and percentage.
    final int rating;
    final int hull;

    ReactorPart(Kind kind, int capacity) {
        this(kind, capacity, 0, 0);
    }

    ReactorPart(Kind kind, int capacity, int rating, int hull) {
        this.kind = kind;
        this.capacity = capacity;
        this.rating = rating;
        this.hull = hull;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static ReactorPart byId(String id) {
        return valueOf(id.toUpperCase(Locale.ROOT));
    }

    public boolean active() {
        return kind != Kind.PRODUCT;
    }

    public boolean storesHeat() {
        return switch (kind) {
            case CELL, VENT, EXCHANGER, CONDENSATOR -> true;
            default -> false;
        };
    }

    public ReactorPart product() {
        return switch (this) {
            case URANIUM_FUEL_ROD -> DEPLETED_URANIUM;
            case DUAL_URANIUM_FUEL_ROD -> DEPLETED_DUAL_URANIUM;
            case QUAD_URANIUM_FUEL_ROD -> DEPLETED_QUAD_URANIUM;
            case MOX_FUEL_ROD -> DEPLETED_MOX;
            case DUAL_MOX_FUEL_ROD -> DEPLETED_DUAL_MOX;
            case QUAD_MOX_FUEL_ROD -> DEPLETED_QUAD_MOX;
            case LITHIUM_FUEL_ROD -> TRITIUM_FUEL_ROD;
            case DEPLETED_ISOTOPE_FUEL_ROD -> RE_ENRICHED_URANIUM;
            default -> throw new IllegalStateException("No reactor product for " + id());
        };
    }
}
