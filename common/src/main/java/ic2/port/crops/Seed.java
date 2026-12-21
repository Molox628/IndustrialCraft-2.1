package ic2.port.crops;

import java.util.Objects;

/** The five values serialized on an IC2 seed bag. */
public record Seed(Crop crop, int growth, int gain, int resistance, int scan) {
    public Seed {
        Objects.requireNonNull(crop);
        if (growth < 0 || gain < 0 || resistance < 0 || scan < 0 || growth > 31 || gain > 31 || resistance > 31 || scan > 4)
            throw new IllegalArgumentException("Invalid crop genome");
    }
    public static Seed base(String item) {
        Crop crop = switch (item) {
            case "minecraft:wheat_seeds" -> Crop.WHEAT;
            case "minecraft:pumpkin_seeds" -> Crop.PUMPKIN;
            case "minecraft:melon_seeds" -> Crop.MELON;
            case "minecraft:nether_wart" -> Crop.NETHER_WART;
            case "ic2:terra_wart" -> Crop.TERRA_WART;
            case "ic2:milk_wart" -> Crop.MILK_WART;
            case "ic2:coffee_beans" -> Crop.COFFEE;
            case "minecraft:sugar_cane" -> Crop.REED;
            case "minecraft:cocoa_beans" -> Crop.COCOA;
            case "minecraft:poppy", "minecraft:blue_orchid", "minecraft:allium", "minecraft:azure_bluet",
                 "minecraft:red_tulip", "minecraft:orange_tulip", "minecraft:white_tulip",
                 "minecraft:pink_tulip", "minecraft:oxeye_daisy" -> Crop.ROSE;
            case "minecraft:dandelion" -> Crop.DANDELION;
            case "minecraft:carrot" -> Crop.CARROTS;
            case "minecraft:potato" -> Crop.POTATO;
            case "minecraft:brown_mushroom" -> Crop.BROWN_MUSHROOM;
            case "minecraft:red_mushroom" -> Crop.RED_MUSHROOM;
            case "minecraft:cactus" -> Crop.EATINGPLANT;
            case "minecraft:beetroot_seeds" -> Crop.BEETROOTS;
            case "minecraft:oak_sapling" -> Crop.OAK_SAPLING;
            case "minecraft:spruce_sapling" -> Crop.SPRUCE_SAPLING;
            case "minecraft:birch_sapling" -> Crop.BIRCH_SAPLING;
            case "minecraft:jungle_sapling" -> Crop.JUNGLE_SAPLING;
            case "minecraft:acacia_sapling" -> Crop.ACACIA_SAPLING;
            case "minecraft:dark_oak_sapling" -> Crop.DARK_OAK_SAPLING;
            default -> null;
        };
        return switch (crop) {
            case null -> null;
            case REED -> new Seed(crop, 3, 0, 2, 0);
            case COCOA -> new Seed(crop, 0, 0, 0, 0);
            default -> new Seed(crop, 1, 1, 1, 0);
        };
    }
    public int initialSize() { return crop == Crop.DANDELION || crop == Crop.ROSE ? 4 : 1; }
    public int scanCost() {
        return switch (scan) { case 0 -> 10; case 1 -> 90; case 2 -> 900; case 3 -> 9000; default -> 0; };
    }
    public Seed analyze() {
        return scan == 4 ? this : new Seed(crop, growth, gain, resistance, scan + 1);
    }
    public int fertility() {
        return 4 + (growth >= 16 ? 1 : 0) + (growth >= 30 ? 1 : 0) + Math.min(0, 27 - resistance);
    }
    public String vanillaSeed() {
        if (growth > 1 || gain > 1 || resistance > 1) return "";
        return switch (crop) {
            case WHEAT -> "wheat_seeds";
            case CARROTS -> "carrot";
            case PUMPKIN -> "pumpkin_seeds";
            case MELON -> "melon_seeds";
            case BEETROOTS -> "beetroot_seeds";
            default -> "";
        };
    }
}
