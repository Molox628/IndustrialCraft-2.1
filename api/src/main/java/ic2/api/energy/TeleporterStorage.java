package ic2.api.energy;

/** Adjacent storage able to pay an instantaneous teleporter cost. Called on the server thread. */
public interface TeleporterStorage {
    int storedEu();
    void useEu(int amount);
}
