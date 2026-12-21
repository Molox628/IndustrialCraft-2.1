package ic2.port.equipment;

/** Convert the original fractional output to whole EU without losing repeated partial charges. */
record PassiveGeneration(int whole, double remainder) {
    static double walking(int fromX, int fromZ, int x, int z) {
        double distance = Math.hypot((double) x - fromX, (double) z - fromZ);
        return distance < 5 ? 0 : Math.min(3, distance / 5);
    }

    static PassiveGeneration accumulate(double previous, double generated) {
        if (!(previous >= 0 && previous < 1)) previous = 0;
        if (!(generated >= 0 && generated <= 3)) generated = 0;
        double sum = previous + generated;
        int count = (int)Math.floor(sum + 1e-12);
        return new PassiveGeneration(count, Math.max(0, sum - count));
    }
}
