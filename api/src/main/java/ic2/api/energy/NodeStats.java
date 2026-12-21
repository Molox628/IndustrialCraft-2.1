package ic2.api.energy;

/**
 * Last completed distribution tick. Energy is measured after cable loss.
 * Voltage is the tier of the peak packet including losses, not the sum of packets.
 */
public record NodeStats(double energyIn, double energyOut, double voltage) {
    public static final NodeStats IDLE = new NodeStats(0, 0, 0);

    public double getEnergyIn() { return energyIn; }
    public double getEnergyOut() { return energyOut; }
    public double getVoltage() { return voltage; }
}
