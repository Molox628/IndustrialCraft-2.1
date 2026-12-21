package ic2.api.energy;

/** Changes to ticking physical EU ports, delivered on the server thread after calculation. */
public interface IEnergyNetEventReceiver {
    void onAdd(EnergyPort port);
    void onRemove(EnergyPort port);
}
