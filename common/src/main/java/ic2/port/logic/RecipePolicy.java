package ic2.port.logic;

import ic2.port.config.ExperimentalConfig;
import java.util.function.BiPredicate;

/** Rezepte disabled IC2 outputs before loading its own recipes. IC2.postInit purged
 * selected non-IC2 crafting recipes independently. Neither list bans the item itself. */
public final class RecipePolicy {
    private static volatile RecipePolicy current = new RecipePolicy("", "", true, false, (id, tag) -> false);
    private final ItemSelection disabled, purged;
    private final BiPredicate<String,String> tags;
    private final boolean coins, enderChest;

    public RecipePolicy(String disable, String purge, boolean coins, boolean disableEnderChest,
                        BiPredicate<String,String> tags) {
        disabled = disable.isBlank() ? null : new ItemSelection(disable);
        purged = purge.isBlank() ? null : new ItemSelection(purge);
        this.coins = coins;
        this.enderChest = !disableEnderChest;
        this.tags = tags;
    }

    public static void configure(BiPredicate<String,String> tags) {
        current = new RecipePolicy(ExperimentalConfig.text("recipes/disable",""),
                ExperimentalConfig.text("recipes/purge",""),
                ExperimentalConfig.flag("recipes/allowCoinCrafting", true),
                ExperimentalConfig.flag("balance/disableEnderChest", false),tags);
    }

    public static RecipePolicy current() { return current; }
    public boolean configured() { return disabled != null || purged != null || !coins || !enderChest; }
    public boolean enderChest() { return enderChest; }

    public boolean industrial(String id) {
        return (coins || !id.equals("ic2:coin")) && (disabled == null || !disabled.matches(id,tags));
    }

    public boolean crafting(String namespace, String id) {
        if (namespace.equals("ic2")) return industrial(id);
        return (enderChest || !id.equals("minecraft:ender_chest")) && (purged == null || !purged.matches(id,tags));
    }

    boolean transformation(char origin, String id, String old, int meta) {
        return switch (origin) {
            case 'I' -> (coins || !id.equals("ic2:coin")) &&
                    (disabled == null || !disabled.matches(id,old,meta,tags));
            case 'V' -> (enderChest || !id.equals("minecraft:ender_chest")) &&
                    (purged == null || !purged.matches(id,old,meta,tags));
            default -> true;
        };
    }

    boolean machine(Recipes.Recipe recipe) {
        // TileEntityCanner.init registers these directly, bypassing Rezepte's output list.
        if (recipe.machine().equals("canner")) return true;
        if (disabled == null && coins) return true;
        for (var output : recipe.outputs()) if (!industrial(output.id())) return false;
        return true;
    }
}
