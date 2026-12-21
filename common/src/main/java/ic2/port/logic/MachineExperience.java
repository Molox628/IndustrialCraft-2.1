package ic2.port.logic;

/** IC2 SmeltingRecipeManager computes the experience of the result, multiplied by its stack size. */
final class MachineExperience {
    private double stored;

    double stored() { return stored; }

    void restore(double amount) {
        if (!Double.isFinite(amount) || amount < 0 || amount > Integer.MAX_VALUE)
            throw new IllegalArgumentException("Invalid furnace experience");
        stored = amount;
    }

    void smelt(Recipes.Stack product) {
        // The metadata in 1.12.2 is a float. Only the running total uses double precision.
        stored += perItem(product.id()) * product.count();
    }

    int collect() {
        int whole = (int)Math.floor(stored);
        stored -= whole;
        return whole;
    }

    /**
     * 1.12.2 FurnaceRecipes and IC2 config/furnace.ini. Forge searched a HashMap by result
     * stack. When both a zero and an explicit ore reward existed for an ingot, use the
     * explicit reward consistently instead of depending on ItemStack identity hash order.
     */
    static float perItem(String id) {
        return switch (id) {
            case "minecraft:gold_ingot", "minecraft:diamond", "minecraft:emerald" -> 1f;
            case "minecraft:iron_ingot", "minecraft:redstone" -> .7f;
            case "minecraft:copper_ingot", "ic2:lead_ingot", "ic2:tin_ingot" -> .5f;
            case "minecraft:baked_potato", "minecraft:terracotta", "minecraft:cooked_chicken",
                    "minecraft:cooked_porkchop", "minecraft:cooked_beef", "minecraft:cooked_mutton",
                    "minecraft:cooked_rabbit", "minecraft:cooked_cod", "minecraft:cooked_salmon" -> .35f;
            case "minecraft:brick", "ic2:rubber" -> .3f;
            case "minecraft:green_dye", "minecraft:lapis_lazuli", "minecraft:quartz" -> .2f;
            case "minecraft:charcoal", "minecraft:sponge" -> .15f;
            case "minecraft:glass", "minecraft:stone", "minecraft:cracked_stone_bricks",
                    "minecraft:nether_brick", "minecraft:coal", "minecraft:popped_chorus_fruit",
                    "minecraft:gold_nugget", "minecraft:iron_nugget", "minecraft:jungle_log",
                    "ic2:dark_coffee" -> .1f;
            default -> id.startsWith("minecraft:") && id.endsWith("_glazed_terracotta") ? .1f : 0f;
        };
    }
}
