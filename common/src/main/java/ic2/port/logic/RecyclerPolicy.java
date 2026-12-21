package ic2.port.logic;

import ic2.port.config.ExperimentalConfig;
import java.util.function.BiPredicate;

/** The same input list controls scrap in the recycler and the cost of scrap in the UU graph. */
final class RecyclerPolicy {
    private static final String DEFAULT = "minecraft:glass_pane,minecraft:stick,minecraft:snowball,"
            + "minecraft:snow_layer,minecraft:snow,IC2:scaffold";
    private final ItemSelection selection;
    private final boolean whitelist;

    RecyclerPolicy() {
        this(ExperimentalConfig.text("balance/recyclerBlacklist", DEFAULT),
                ExperimentalConfig.text("balance/recyclerWhitelist", ""));
    }

    RecyclerPolicy(String deny, String allow) {
        whitelist = !allow.replace(",","").isBlank();
        selection = new ItemSelection(whitelist ? allow : deny);
    }

    boolean eligible(String item, BiPredicate<String,String> hasTag) {
        return selection.matches(item,hasTag) == whitelist;
    }

    boolean eligible(String item, String old, int meta, BiPredicate<String,String> hasTag) {
        return selection.matches(item,old,meta,hasTag) == whitelist;
    }
}
