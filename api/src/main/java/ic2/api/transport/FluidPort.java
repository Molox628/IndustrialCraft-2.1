package ic2.api.transport;

/** Adjacent server-side fluid endpoint. Registry IDs include namespaces, quantities are mB.
 * Simulation returns the quantity that would move, without changing state. */
public interface FluidPort {
    /** True even when the tank is full or empty. Shared block entity types may lack a tank on some variants. */
    default boolean hasFluidPort() { return true; }
    long fill(String fluidId, long milliBuckets, boolean simulate);
    long drain(String fluidId, long milliBuckets, boolean simulate);
    /** Fluid available for extraction, or an empty string. */
    String fluidId();
}
