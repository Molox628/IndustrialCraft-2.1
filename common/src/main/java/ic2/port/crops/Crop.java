package ic2.port.crops;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.random.RandomGenerator;

/** Card data from IC2Crops, the individual crop cards and GenericCropCard. */
public enum Crop {
    // Maximum stage, stage after harvest, tier, five crop properties, attributes, regular gain, optional gains.
    WEED(5, 1, 0, 0,0,1,0,5, "Weed Bad", ""),
    WHEAT(7, 2, 1, 0,4,0,0,2, "Yellow Food Wheat", "wheat"),
    PUMPKIN(4, 3, 1, 0,1,0,3,1, "Orange Decoration Stem", "pumpkin"),
    MELON(4, 3, 2, 0,4,0,2,0, "Green Food Stem", "melon"),
    DANDELION(4, 3, 2, 1,1,0,5,1, "Yellow Flower", "yellow_dye"),
    ROSE(4, 3, 2, 1,1,0,5,1, "Red Flower Rose", "red_dye"),
    BLACKTHORN(4, 3, 2, 1,1,0,5,1, "Black Flower Rose", "ink_sac"),
    TULIP(4, 3, 2, 1,1,0,5,1, "Purple Flower Tulip", "purple_dye"),
    CYAZINT(4, 3, 2, 1,1,0,5,1, "Blue Flower", "cyan_dye"),
    VENOMILIA(6, 3, 3, 3,1,3,3,3, "Purple Flower Tulip Poison", "purple_dye"),
    REED(3, 1, 2, 0,0,1,0,2, "Reed", "sugar_cane"),
    STICKREED(4, 1, 4, 2,0,1,0,1, "Reed Resin", "ic2:resin"),
    COCOA(4, 3, 3, 1,3,0,4,0, "Brown Food Stem", "cocoa_beans"),
    FLAX(4, 1, 2, 1,1,2,0,1, "Silk Vine Addictive", "string"),
    FERRU(4, 2, 6, 2,0,0,1,0, "Gray Leaves Metal", "ic2:small_iron_dust"),
    AURELIA(5, 2, 6, 2,0,0,2,0, "Gold Leaves Metal", "ic2:small_gold_dust"),
    REDWHEAT(7, 2, 6, 3,0,0,2,0, "Red Redstone Wheat", "redstone"),
    NETHER_WART(3, 1, 5, 4,2,0,2,1, "Red Nether Ingredient Soulsand", "nether_wart"),
    TERRA_WART(3, 1, 5, 2,4,0,3,0, "Blue Aether Consumable Snow", "ic2:terra_wart"),
    COFFEE(5, 3, 7, 1,4,1,2,0, "Leaves Ingredient Beans", "ic2:coffee_beans"),
    HOPS(7, 3, 5, 2,2,0,1,1, "Green Ingredient Wheat", "ic2:hops"),
    CARROTS(3, 1, 2, 0,4,0,0,2, "Orange Food Carrots", "carrot"),
    POTATO(4, 1, 2, 0,4,0,0,2, "Yellow Food Potato", "potato"),
    RED_MUSHROOM(3, 1, 2, 0,4,0,0,4, "Red Food Mushroom", "red_mushroom"),
    BROWN_MUSHROOM(3, 1, 2, 0,4,0,0,4, "Brown Food Mushroom", "brown_mushroom"),
    EATINGPLANT(6, 1, 6, 1,1,3,1,4, "Bad Food", "cactus"),
    CYPRIUM(4, 2, 6, 2,0,0,1,0, "Orange Leaves Metal", "ic2:small_copper_dust"),
    STAGNIUM(4, 2, 6, 2,0,0,1,0, "Shiny Leaves Metal", "ic2:small_tin_dust"),
    PLUMBISCUS(4, 2, 6, 2,0,0,1,0, "Dense Leaves Metal", "ic2:small_lead_dust"),
    SHINING(5, 2, 6, 2,0,0,2,0, "Silver Leaves Metal", "ic2:small_silver_dust"),
    BEETROOTS(3, 1, 1, 0,4,0,1,2, "Red Food Beetroot", "beetroot"),
    OAK_SAPLING(5, 4, 3, 1,0,4,4,0, "Leaves Sapling Green", "oak_log"),
    SPRUCE_SAPLING(5, 4, 3, 1,0,4,4,0, "Leaves Sapling Green", "spruce_log"),
    BIRCH_SAPLING(5, 4, 3, 1,0,4,4,0, "Leaves Sapling Green", "birch_log"),
    JUNGLE_SAPLING(5, 4, 3, 1,0,4,4,0, "Leaves Sapling Green", "jungle_log"),
    ACACIA_SAPLING(5, 4, 3, 1,0,4,4,0, "Leaves Sapling Green", "acacia_log"),
    DARK_OAK_SAPLING(5, 4, 3, 1,0,4,4,0, "Leaves Sapling Green", "dark_oak_log"),
    BLAZEREED(4, 1, 6, 0,4,1,0,0, "Fire Blaze Reed Sulfur", "blaze_powder", "blaze_rod", "ic2:sulfur_dust"),
    BOBS_YER_UNCLE_RANKS_BERRIES(4, 1, 11, 4,0,8,2,9, "Shiny Vine Emerald Berylium Crystal", "ic2:bobs_yer_uncle_ranks_berry", "emerald"),
    CORIUM(4, 1, 6, 0,2,3,1,0, "Cow Silk Vine", "leather"),
    CORPSE_PLANT(4, 1, 5, 0,2,1,0,3, "Toxic Undead Vine Edible Rotten", "rotten_flesh", "bone", "bone_meal", "bone_meal"),
    CREEPER_WEED(4, 1, 7, 3,0,5,1,3, "Creeper Vine Explosive Fire Sulfur Saltpeter Coal", "gunpowder"),
    DIAREED(4, 1, 12, 5,0,10,2,10, "Fire Shiny Reed Coal Diamond Crystal", "ic2:small_diamond_dust", "diamond"),
    EGG_PLANT(3, 2, 6, 0,4,1,0,0, "Chicken Egg Edible Feather Flower Addictive", "egg", "chicken", "feather", "feather", "feather"),
    ENDER_BLOSSOM(4, 1, 10, 5,0,2,1,6, "Ender Flower Shiny", "ic2:ender_pearl_dust", "ender_pearl", "ender_pearl", "ender_eye"),
    MEAT_ROSE(4, 1, 7, 0,4,1,3,0, "Edible Flower Cow Chicken Pig Sheep", "pink_dye", "beef", "porkchop", "chicken", "mutton"),
    MILK_WART(3, 1, 6, 0,3,0,1,0, "Edible Milk Cow", "ic2:milk_wart"),
    OIL_BERRIES(3, 1, 9, 6,1,2,1,12, "Fire Dark Reed Rotten Coal Oil", "ic2:oil_berry"),
    SLIME_PLANT(4, 3, 6, 3,0,0,0,2, "Slime Bouncy Sticky Bush", "slime_ball"),
    SPIDERNIP(4, 1, 4, 2,1,4,1,3, "Toxic Silk Spider Flower Ingredient Addictive", "string", "spider_eye", "cobweb"),
    TEARSTALKS(4, 1, 8, 1,2,0,0,0, "Healing Nether Ingredient Reed Ghast", "ghast_tear"),
    WITHEREED(4, 1, 8, 2,0,4,1,3, "Fire Undead Reed Coal Rotten Wither", "ic2:coal_dust", "coal", "coal");

    public final int maxSize, tier;
    public final String product;
    public final List<String> attributes, extras;
    private final int regrowth;
    private final int[] properties;
    private final String id;

    Crop(int maxSize, int regrowth, int tier, int chemistry, int consumable, int defensive, int colorful,
         int weed, String attributes, String gain, String... extras) {
        this.maxSize = maxSize;
        this.regrowth = regrowth;
        this.tier = tier;
        this.properties = new int[]{chemistry, consumable, defensive, colorful, weed};
        this.attributes = List.of(attributes.split(" "));
        this.product = gain;
        this.extras = List.of(extras);
        this.id = name().toLowerCase(Locale.ROOT);
    }

    /** Frame 0 is a single stick, 1 is crossed sticks. Remaining frames are in card/stage order. */
    private static final int[] START = new int[values().length];
    public static final int LAST_FRAME;
    static {
        int next = 2;
        for (Crop crop : values()) {
            START[crop.ordinal()] = next;
            next += crop.maxSize;
        }
        LAST_FRAME = next - 1;
    }

    public String id() { return id; }

    /** HandHeldCropnalyzer shows the discoverer recorded on each 2.8.222 card. */
    public String discoveredBy() {
        return switch (this) {
            case WHEAT, PUMPKIN, DANDELION, ROSE, REED, COCOA, NETHER_WART, CARROTS, BEETROOTS -> "Notch";
            case BLACKTHORN, TULIP, CYAZINT -> "Alblaka";
            case MELON -> "Chao";
            case STICKREED, REDWHEAT -> "raa1337";
            case FLAX -> "Eloraam";
            case VENOMILIA -> "raGan";
            case EATINGPLANT -> "Hasudako";
            case COFFEE -> "Snoochy";
            case OAK_SAPLING, SPRUCE_SAPLING, BIRCH_SAPLING, JUNGLE_SAPLING, ACACIA_SAPLING, DARK_OAK_SAPLING -> "Speiger";
            case BLAZEREED, MILK_WART -> "Mr. Brain";
            case BOBS_YER_UNCLE_RANKS_BERRIES -> "GenerikB";
            case CORIUM -> "Gregorius Techneticies";
            case CORPSE_PLANT, SPIDERNIP -> "Mr. Kenny";
            case CREEPER_WEED -> "General Spaz";
            case DIAREED -> "Diareed";
            case EGG_PLANT -> "Link";
            case ENDER_BLOSSOM -> "RichardG";
            case MEAT_ROSE -> "VintageBeef";
            case OIL_BERRIES -> "Spacetoad";
            case SLIME_PLANT, TEARSTALKS -> "Neowulf";
            case WITHEREED -> "CovertJaguar";
            default -> "IC2 Team";
        };
    }

    public String description(int line) {
        if (line < 0 || line > 1 || attributes.size() <= line * 2) return "";
        var pair = attributes.subList(line * 2, Math.min(line * 2 + 2, attributes.size()));
        return String.join(", ", pair) + (line == 0 && attributes.size() >= 3 ? "," : "");
    }
    public int frame(int size) { return START[ordinal()] + size - 1; }
    public static Crop find(String id) {
        return Arrays.stream(values()).filter(c -> c.id.equals(id)).findFirst().orElse(null);
    }

    public int ratioTo(Crop parent) {
        if (this == parent) return 500;
        int weight = 0;
        for (int i = 0; i < properties.length; i++)
            weight += 2 - Math.abs(properties[i] - parent.properties[i]);
        for (String attribute : attributes)
            for (String other : parent.attributes)
                if (attribute.equalsIgnoreCase(other)) weight += 5;
        int diff = tier - parent.tier;
        if (diff > 1) weight -= 2 * diff;
        if (diff < -3) weight += diff;
        return Math.max(0, weight);
    }

    public int duration(int size, int air, boolean swampOrMountain) {
        return switch (this) {
            case WEED -> 300;
            case MELON -> size == 3 ? 700 : 250;
            case PUMPKIN -> size == 3 ? 600 : 200;
            case DANDELION, ROSE, BLACKTHORN, CYAZINT, TULIP -> size == 3 ? 600 : 400;
            case VENOMILIA -> size >= 3 ? 600 : 400;
            case REED, RED_MUSHROOM, BROWN_MUSHROOM -> 200;
            case STICKREED -> size == 4 ? 400 : 100;
            case COCOA -> size == 3 ? 900 : 400;
            case COFFEE -> size == 3 ? 700 : size == 4 ? 2100 : 1400;
            case FERRU, CYPRIUM, PLUMBISCUS, STAGNIUM -> size == 3 ? 2000 : 800;
            case AURELIA, SHINING -> size == 4 ? 2200 : 750;
            case REDWHEAT, HOPS -> 600;
            case EATINGPLANT -> (int) (1200 * ((swampOrMountain ? 1f / 1.5f : 1f) / (1f + air / 10f)));
            case OAK_SAPLING, BIRCH_SAPLING, SPRUCE_SAPLING, JUNGLE_SAPLING, ACACIA_SAPLING, DARK_OAK_SAPLING ->
                    size >= 4 ? 150 : 600;
            case EGG_PLANT, MILK_WART -> tier * 900;
            case MEAT_ROSE -> tier * 1500;
            case SPIDERNIP -> tier * 600;
            default -> tier * 200;
        };
    }

    public boolean canGrow(int size, Plot.Terrain terrain, int water, int fertilizer) {
        if (size >= maxSize) return false;
        int light = terrain.light();
        return switch (this) {
            case RED_MUSHROOM, BROWN_MUSHROOM -> water > 0;
            case COCOA -> fertilizer >= 3;
            case REDWHEAT -> light >= 5 && light <= 10;
            case VENOMILIA -> size == 5 || light >= 12;
            case DANDELION, ROSE, BLACKTHORN, CYAZINT, TULIP -> light >= 12;
            case WHEAT, PUMPKIN, MELON, FLAX, COFFEE, HOPS, CARROTS, POTATO, BEETROOTS,
                 OAK_SAPLING, BIRCH_SAPLING, SPRUCE_SAPLING, JUNGLE_SAPLING, ACACIA_SAPLING, DARK_OAK_SAPLING -> light >= 9;
            case EATINGPLANT -> light > 10 && (size < 3 || terrain.roots().contains("lava"));
            case FERRU, CYPRIUM, PLUMBISCUS, STAGNIUM, AURELIA, SHINING ->
                    size < maxSize - 1 || terrain.roots().contains(product.substring(10, product.length() - 5));
            default -> true;
        };
    }

    public int influence(int humidity, int nutrients, int air) {
        return switch (this) {
            case PUMPKIN, MELON -> (int) (humidity * 1.1 + nutrients * 0.9 + air);
            case REED, STICKREED -> (int) (humidity * 1.2 + nutrients + air * 0.8);
            case COFFEE -> (int) (humidity * 0.4 + nutrients * 1.4 + air * 1.2);
            case COCOA -> (int) (humidity * 0.8 + nutrients * 1.3 + air * 0.9);
            default -> humidity + nutrients + air;
        };
    }

    public int optimal() {
        return switch (this) {
            case EATINGPLANT, VENOMILIA -> 4;
            case POTATO -> 3;
            case WEED -> 1;
            default -> maxSize;
        };
    }
    public boolean canHarvest(int size) {
        return switch (this) {
            case WEED -> false;
            case EATINGPLANT -> size == 4 || size == 5;
            case COFFEE, VENOMILIA -> size >= 4;
            case POTATO -> size >= 3;
            case REED, STICKREED -> size > 1;
            default -> size == maxSize;
        };
    }
    public double dropChance() {
        return switch (this) {
            case NETHER_WART -> 2;
            case TERRA_WART -> .8;
            case REDWHEAT -> .5;
            case FERRU, CYPRIUM, PLUMBISCUS, STAGNIUM -> Math.pow(.95, tier) / 2;
            default -> Math.pow(.95, tier);
        };
    }
    public boolean canCross(int size) { return size >= (ordinal() >= BLAZEREED.ordinal() ? maxSize - 1 : 3); }
    public int regrowth(int size, RandomGenerator random) {
        return this == STICKREED && size == 4 ? 3 - random.nextInt(3) : regrowth;
    }
}
