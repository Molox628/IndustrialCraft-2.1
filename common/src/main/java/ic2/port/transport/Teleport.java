package ic2.port.transport;

import ic2.api.energy.TeleporterStorage;
import java.util.List;

public final class Teleport {
    public static int cost(int weight,double distance) {
        if (weight < 0 || !Double.isFinite(distance) || distance < 0) throw new IllegalArgumentException();
        return (int)(weight * Math.pow(distance + 10.0, .7) * 5.0);
    }
    public static boolean pay(List<? extends TeleporterStorage> storages, int energy) {
        if (energy <= 0 || storages.stream().mapToLong(TeleporterStorage::storedEu).sum() < energy) return false;
        while (energy > 0) {
            int active = (int)storages.stream().filter(s -> s.storedEu() > 0).count();
            if (active == 0) throw new IllegalStateException("Invalid teleporter energy source");
            int share = Math.ceilDiv(energy,active);
            for (var source : storages) {
                int used = Math.min(Math.min(share,energy),source.storedEu());
                if (used > 0) source.useEu(used);
                energy -= used;
            }
        }
        return true;
    }
    private Teleport() {}
}
