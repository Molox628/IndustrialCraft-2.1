package ic2.port.worldgen;

import ic2.port.config.ExperimentalConfig;
import java.util.Arrays;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

/** New chunks only. IC2 reads these settings at startup. No persistent world data is modified. */
public final class WorldRules {
    private WorldRules() {}

    // Forge 14.23.5.2859 GameRegistry.generateWorld, followed by Ic2WorldDecorator.generate's five seeds.
    public enum Stream {
        RUBBER, COPPER, TIN, URANIUM, LEAD;

        public Random random(long world, int chunkX, int chunkZ) {
            var generator = new Random(world);
            long x = generator.nextLong() >> 3, z = generator.nextLong() >> 3;
            generator.setSeed((x * chunkX + z * chunkZ) ^ world);
            for (int i = 0; i < ordinal(); i++) generator.nextLong();
            generator.setSeed(generator.nextLong());
            return generator;
        }
    }

    public enum Distribution {
        UNIFORM, TRIANGLE, RAMP, REVRAMP, SMOOTH;

        int sample(Random random, int span) {
            return switch (this) {
                case UNIFORM -> random.nextInt(span);
                case TRIANGLE -> random.nextInt(span / 2 + 1) + random.nextInt(span - span / 2);
                case RAMP -> span - 1 - (int)Math.sqrt(random.nextInt(span * span));
                case REVRAMP -> (int)Math.sqrt(random.nextInt(span * span));
                case SMOOTH -> {
                    int a = (span * 4 + 6) / 7;
                    int b = ((span - a + 1) * 2 + 2) / 3;
                    yield random.nextInt(a) + random.nextInt(b) + random.nextInt(span - a - b + 2);
                }
            };
        }
    }

    // Decoration order differs from random stream order in Ic2WorldDecorator.
    public enum Ore {
        COPPER(15,10,68,Distribution.SMOOTH), LEAD(8,4,64,Distribution.UNIFORM),
        TIN(25,6,40,Distribution.UNIFORM), URANIUM(20,3,64,Distribution.UNIFORM);

        private final int count, size, max;
        private final Distribution distribution;

        Ore(int count,int size,int max,Distribution distribution) {
            this.count=count;
            this.size=size;
            this.max=max;
            this.distribution=distribution;
        }

        public String id() { return name().toLowerCase(Locale.ROOT); }

        public Deposit settings() {
            String path="worldgen/"+id()+"/";
            boolean enabled=ExperimentalConfig.flag(path+"enabled",true)
                    && (this!=COPPER || ExperimentalConfig.flag(path+"additional",false));
            Distribution profile=distribution;
            for (var value:Distribution.values()) {
                if (value.name().equalsIgnoreCase(ExperimentalConfig.text(path+"distribution",""))) profile=value;
            }
            return new Deposit(Stream.valueOf(name()), enabled,
                    integer(path+"count",count,256), integer(path+"size",size,40),
                    integer(path+"minHeight",0,4096), integer(path+"maxHeight",max,4096),
                    profile, ExperimentalConfig.flag("worldgen/normalizeHeight",true),
                    factor("worldgen/oreDensityFactor"));
        }
    }

    public record Deposit(Stream stream, boolean enabled, int count, int size, int min, int max,
                          Distribution distribution, boolean normalize, float density) {
        public boolean active() { return enabled && count>0 && size>0 && density>0; }

        public Band band(int sea, int maxY) {
            int base = normalize ? Math.max(0, sea+1) : 64;
            int low = Math.clamp(min*base/64, 0, maxY-1);
            int high = Math.clamp(max*base/64, low+1, maxY);
            return new Band(low, high, Math.min(256, count*(density*base)/64f), distribution);
        }
    }

    /** Configured ranges apply to the sample position, not every voxel of the vein. */
    public record Band(int min, int max, float mean, Distribution distribution) {
        public int attempts(Random random) {
            return Math.clamp(Math.round(random.nextGaussian()*Math.sqrt(mean)+mean),0,256);
        }
        public int height(Random random) { return min+distribution.sample(random,max-min); }
    }

    public record Grove(boolean enabled, float density, Set<String> blacklist) {
        public static Grove settings() {
            var blacklist=Arrays.stream(ExperimentalConfig.text("worldgen/rubberTreeBlacklist","").split(","))
                    .map(String::strip).filter(s -> !s.isEmpty()).map(name -> switch (name) {
                        case "0" -> "minecraft:overworld";
                        case "-1" -> "minecraft:the_nether";
                        case "1" -> "minecraft:the_end";
                        default -> name;
                    }).collect(Collectors.toUnmodifiableSet());
            return new Grove(ExperimentalConfig.flag("worldgen/rubberTree",true),
                    factor("worldgen/treeDensityFactor"),blacklist);
        }

        public boolean active(String dimension) { return enabled && density>0 && !blacklist.contains(dimension); }

        /** Four bit masks, one bit per corner. A swamp may also be a forest. */
        public int attempts(Random random, int swamps, int woods) {
            int weight=0;
            for (int bit=1; bit<=8; bit<<=1) {
                if ((swamps & bit)!=0) weight+=random.nextInt(10)+5;
                if ((woods & bit)!=0) weight+=random.nextInt(5)+1;
            }
            int count=Math.min(256,Math.round(weight*density)/2);
            return count>0 && random.nextInt(100)<count ? count : 0;
        }
    }

    private static int integer(String key, int fallback, int max) {
        return Math.clamp((int)ExperimentalConfig.number(key, fallback),0,max);
    }
    private static float factor(String key) {
        return (float)Math.clamp(ExperimentalConfig.number(key,1),0,256);
    }
}
