package ic2.port.crops;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.random.RandomGenerator;

import static ic2.port.crops.Crop.*;

/** A plot advances once per 256 game ticks. */
public final class Plot {
    public static final int INTERVAL = 256;
    public record Terrain(int light, int humidity, int nutrients, int air, boolean swampOrMountain, Set<String> roots,
                          boolean includesStorage) {
        public Terrain(int light, int humidity, int nutrients, int air, boolean swampOrMountain, Set<String> roots) {
            this(light, humidity, nutrients, air, swampOrMountain, roots, false);
        }
        public static int humidityBonus(float rainfall, float temperature) {
            int rain = Math.clamp((int) (25f * rainfall - 12.5), -10, 10);
            int coefficient = (int) (Math.abs(rain) * (-2 * Math.pow(temperature, 2) + 4f * temperature - 1));
            return rain + Math.clamp(coefficient, -10, 10);
        }
    }
    public record Drop(String item, int count) {}
    public record State(Seed seed, int size, int points, int water, int fertilizer, int herbicide, boolean crossing) {}
    private final Set<Crop> disabled;
    public Plot() { this(Set.of()); }
    public Plot(Set<Crop> disabled) { this.disabled = Set.copyOf(disabled); }
    private Seed seed;
    private int size = 1, points, water, fertilizer, herbicide;
    private boolean crossing;

    public Seed seed() { return seed; }
    public Crop crop() { return seed == null ? null : seed.crop(); }
    public int size() { return size; }
    public int points() { return points; }
    public int frame() { return seed == null ? crossing ? 1 : 0 : crop().frame(size); }
    public boolean crossing() { return crossing; }
    public boolean doubleSticks() {
        if (seed != null || crossing) return false;
        return crossing = true;
    }
    public State state() { return new State(seed, size, points, water, fertilizer, herbicide, crossing); }
    public void restore(State state) {
        seed = state.seed();
        size = seed == null ? 1 : Math.clamp(state.size(), 1, crop().maxSize);
        points = Math.max(0, state.points());
        water = Math.clamp(state.water(), 0, 200);
        fertilizer = Math.clamp(state.fertilizer(), 0, 199);
        herbicide = Math.clamp(state.herbicide(), 0, 150);
        crossing = state.crossing();
    }
    public int waterSpace() { return 200 - water; }
    public int weedExSpace(boolean manual) { return Math.max(0, (manual ? 100 : 150) - herbicide); }
    public int hydrate(int available) {
        int used = Math.clamp(available, 0, waterSpace());
        water += used;
        return used;
    }
    public int weedEx(int available, boolean manual) {
        int used = Math.clamp(available, 0, weedExSpace(manual));
        herbicide += used;
        return used;
    }
    public boolean fertilize(boolean manual) {
        if (fertilizer >= 100) return false;
        fertilizer += manual ? 100 : 90;
        return true;
    }
    private void reset(Seed next) {
        seed = next;
        size = 1;
        points = 0;
    }
    public void clear() { reset(null); crossing = false; }
    /** The trowel removes only the weed. TileEntityCrop.reset leaves crossingBase intact. */
    public int weed() {
        if (crop() != WEED) return 0;
        int removed = size;
        reset(null);
        return removed;
    }
    public boolean plant(Seed next, boolean bag, Terrain environment) {
        if (next == null || next.crop() == WEED || disabled.contains(next.crop()) || crossing || seed != null) return false;
        if (bag && !next.crop().canGrow(1, environment, water, fertilizer)) return false;
        reset(next);
        if (!bag) size = next.initialSize();
        return true;
    }
    int storedHumidity() { return (water >= 5 ? 2 : 0) + (water + 24) / 25; }
    int storedNutrients() { return (fertilizer + 19) / 20; }
    public int humidity(Terrain environment) {
        return environment.humidity + (environment.includesStorage ? 0 : storedHumidity());
    }
    public int nutrients(Terrain environment) {
        return environment.nutrients + (environment.includesStorage ? 0 : storedNutrients());
    }
    public int growthRate(Terrain env, RandomGenerator random) {
        int base = 3 + random.nextInt(7) + seed.growth();
        int required = Math.max(0, (crop().tier - 1) * 4 + seed.growth() + seed.gain() + seed.resistance());
        int provided = crop().influence(humidity(env), nutrients(env), env.air) * 5;
        int deficit = 4 * (required - provided);
        if (deficit > 100 && random.nextInt(32) > seed.resistance()) return -1;
        return Math.max(0, base * (100 + (deficit > 0 ? -deficit : provided - required)) / 100);
    }
    public boolean isWeed() {
        if (seed == null) return false;
        if (crop() == VENOMILIA) return size == 5 && seed.growth() >= 8;
        return size >= 2 && (crop() == WEED || seed.growth() >= 24);
    }
    public boolean infest(Plot target, RandomGenerator random) {
        if (disabled.contains(WEED) || !isWeed() || target.isWeed()) return false;
        if (target.seed != null) {
            if (random.nextInt(32) < target.seed.resistance()) return false;
            if (target.herbicide > 0) {
                target.herbicide = Math.max(0, target.herbicide - 5);
                return false;
            }
        }
        int growth = Math.max(seed.growth(), target.seed == null ? 0 : target.seed.growth());
        if (growth < 31 && random.nextBoolean()) growth++;
        target.reset(new Seed(WEED, growth, 0, 0, 0));
        return true;
    }
    public void feed(Terrain env) {
        if (crop() == EATINGPLANT && crop().canGrow(size, env, water, fertilizer)) points += 100;
    }
    public void releasePoison() {
        if (crop() == VENOMILIA && size == 5) size = 4;
    }

    /** Returns true when the game should try to spread weeds to one horizontal neighbour. */
    public boolean tick(Terrain env, List<Plot> neighbours, RandomGenerator random) {
        if (seed == null && crossing) breed(env, neighbours, random);
        if (seed == null) {
            if (random.nextInt(100) != 0 || herbicide > 0 || disabled.contains(WEED)) {
                if (herbicide > 0 && random.nextInt(10) == 0) herbicide--;
                return false;
            }
            reset(new Seed(WEED, 0, 0, 0, 0));
        }
        if (crop() == NETHER_WART || crop() == TERRA_WART) {
            boolean nether = crop() == NETHER_WART;
            if (env.roots.contains(nether ? "soul_sand" : "snow_block")) {
                if (size < crop().maxSize) points += 100;
            } else if (env.roots.contains(nether ? "snow_block" : "soul_sand") && random.nextInt(300) == 0) {
                Crop other = nether ? TERRA_WART : NETHER_WART;
                if (!disabled.contains(other)) seed = new Seed(other, seed.growth(), seed.gain(), seed.resistance(), seed.scan());
            }
        }
        if (crop().canGrow(size, env, water, fertilizer)) {
            int growth = growthRate(env, random);
            if (growth < 0) { reset(null); return false; }
            points += growth;
            if (points >= crop().duration(size, env.air, env.swampOrMountain)) {
                points = 0;
                size++;
            }
        }
        if (fertilizer > 0) fertilizer--;
        if (water > 0) water--;
        return isWeed() && random.nextInt(50) - seed.growth() <= 2;
    }

    private boolean available(Plot other, Terrain env, RandomGenerator random) {
        return other.seed != null && other.crop().canGrow(1, env, water, fertilizer)
                && other.crop().canCross(other.size) && other.seed.fertility() >= random.nextInt(16);
    }
    private void breed(Terrain env, List<Plot> neighbours, RandomGenerator random) {
        if (random.nextInt(3) == 0) {
            List<Seed> parents = new ArrayList<>(4);
            for (Plot neighbour : neighbours)
                if (available(neighbour, env, random)) parents.add(neighbour.seed);
            if (parents.size() >= 2) {
                var child = cross(env, parents, random);
                if (child != null) { reset(child); crossing = false; return; }
            }
        }
        if (neighbours.size() == 1 && available(neighbours.getFirst(), env, random)) {
            Seed p = neighbours.getFirst().seed;
            reset(new Seed(p.crop(), p.growth(), p.gain(), p.resistance(), 0));
            crossing = false;
        }
    }
    public Seed cross(Terrain env, List<Seed> parents, RandomGenerator random) {
        int count = parents.size();
        if (count < 2 || count > 4) throw new IllegalArgumentException("Two to four parents required");
        Crop[] cards = Crop.values();
        int total = 0;
        int[] weights = new int[cards.length];
        for (Crop candidate : cards) {
            if (!disabled.contains(candidate) && candidate.canGrow(1, env, water, fertilizer))
                for (Seed parent : parents) total += candidate.ratioTo(parent.crop());
            weights[candidate.ordinal()] = total;
        }
        if (total == 0) return null;
        int draw = random.nextInt(total), index = 0;
        while (weights[index] <= draw) index++;
        int growth = 0, gain = 0, resistance = 0;
        for (Seed p : parents) {
            growth += p.growth();
            gain += p.gain();
            resistance += p.resistance();
        }
        return new Seed(cards[index], mutate(growth, count, random), mutate(gain, count, random),
                mutate(resistance, count, random), 0);
    }
    private static int mutate(int sum, int count, RandomGenerator random) {
        return Math.clamp(sum / count + random.nextInt(1 + 2 * count) - count, 0, 31);
    }

    public int seedCount(RandomGenerator random) {
        if (seed == null || size == 1) return 0;
        float base = size == 2 ? .25f : .5f;
        for (int i = 0; i < crop().tier; ++i) base *= .8;
        float first = (float) (base * Math.pow(1.1, seed.resistance()));
        if (!crop().canHarvest(size)) return random.nextFloat() <= first * 1.5f ? 1 : 0;
        int drops = random.nextFloat() <= (first + 1f) * .8f ? 1 : 0;
        float second = base + seed.growth() / 100f;
        for (int i = 23; i < seed.gain(); i++) second *= .95f;
        return drops + (random.nextFloat() <= second ? 1 : 0);
    }
    public List<Drop> harvest(boolean powered, RandomGenerator random) {
        if (seed == null || !crop().canHarvest(size)) return List.of();
        double chance = crop().dropChance() * Math.pow(1.03, seed.gain());
        int count = (int) Math.max(0L, Math.round(random.nextGaussian() * chance * .6827 + chance));
        var drops = new ArrayList<Drop>();
        for (int i = 0; i < count; i++) gains(drops, powered, random);
        size = crop().regrowth(size, random);
        return drops;
    }
    private void gains(List<Drop> drops, boolean powered, RandomGenerator random) {
        Crop c = crop();
        String item = c.product;
        int amount = 1;
        if (c == COFFEE && size == 4) return;
        if (c == VENOMILIA && size == 5) item = "ic2:grin_powder";
        if (c == POTATO && size == 4 && random.nextInt(20) == 0) item = "poisonous_potato";
        if (c == REDWHEAT && !powered && !random.nextBoolean()) item = "wheat";
        if (c == REED || c == STICKREED && size < 4) { item = "sugar_cane"; amount = size - 1; }
        if (c == MELON && random.nextInt(3) != 0) { item = "melon_slice"; amount = random.nextInt(4) + 2; }
        List<String> extras = new ArrayList<>(2);
        if (c.id().endsWith("_sapling") && random.nextInt(100) >= 75) extras.add(c.id());
        if (c == OAK_SAPLING && random.nextInt(100) >= 75) extras.add("apple");
        if (!c.extras.isEmpty()) {
            int index = random.nextInt(2 * c.extras.size() + 2);
            if (index < c.extras.size()) extras.add(c.extras.get(index));
        }
        add(drops, item, amount, random);
        for (String extra : extras) add(drops, extra, 1, random);
    }
    private void add(List<Drop> drops, String item, int count, RandomGenerator random) {
        drops.add(new Drop(item, random.nextInt(100) <= seed.gain() ? count + 1 : count));
    }
}
