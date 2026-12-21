package ic2.port.generation;

import java.util.concurrent.ThreadLocalRandom;

/** IC2 2.8.222 TileEntityBaseGenerator samples its activity meter before counting the
 * current tick. The random initial phase spreads front-panel updates across the world.
 * This transient display history never controls production, fuel or available EU. */
final class ActivityMeter {
    private int phase;
    private int balance;

    static ActivityMeter forGenerator(Generation kind) {
        return switch (kind) {
            case SOLAR_GENERATOR, WIND_GENERATOR, WATER_GENERATOR, RT_GENERATOR ->
                    new ActivityMeter(ThreadLocalRandom.current().nextInt(256));
            default -> null;
        };
    }

    ActivityMeter(int phase) {
        this.phase = phase & 255;
    }

    boolean tick(boolean previous, boolean producing) {
        if (phase == 0) {
            previous = balance > 0;
            balance = 0;
        }
        balance += producing ? 1 : -1;
        phase = (phase + 1) & 255;
        return previous;
    }
}
