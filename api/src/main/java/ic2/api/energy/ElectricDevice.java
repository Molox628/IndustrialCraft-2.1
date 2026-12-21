package ic2.api.energy;

/** Implement on a non-stackable item. Charge belongs to the individual stack, in whole EU. */
public interface ElectricDevice {
    int tier();
    int capacity();
    int transferLimit();
    default boolean canProvideEnergy() { return false; }
}
