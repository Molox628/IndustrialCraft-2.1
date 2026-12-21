package ic2.port.config;

import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.InteractionEvent;
import ic2.port.logic.RecipePolicy;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.level.block.Blocks;

/** Fixed outputs are filtered at server recipe load. Do not guess results of dynamic recipes. */
public final class RecipeSettings {
    private RecipeSettings() {}

    public static void register() {
        RecipePolicy.configure((id,name) -> {
            var tag = Identifier.tryParse(name);
            var item = Identifier.tryParse(id);
            return tag != null && item != null && BuiltInRegistries.ITEM.getOptional(item)
                    .map(i -> i.builtInRegistryHolder().is(TagKey.create(Registries.ITEM,tag))).orElse(false);
        });
        // Protect existing saves when importing an old IC2.ini. Disable the vanilla screen and
        // crafting without deleting already placed blocks or altering a player's Ender inventory.
        if (!RecipePolicy.current().enderChest()) InteractionEvent.RIGHT_CLICK_BLOCK.register(
                (player,hand,pos,side) -> player.level().getBlockState(pos).is(Blocks.ENDER_CHEST)
                        ? EventResult.interruptFalse() : EventResult.pass());
    }

    // The hidden recipes in 2.8.222 still match when crafted manually. Forge excluded
    // their ingredients from the recipe book, independently of the optional NEI listing.
    public static boolean secret(RecipeHolder<?> recipe) {
        var key=recipe.id().identifier();
        if (!key.getNamespace().equals("ic2")) return false;
        return switch (key.getPath()) {
            case "nuke","progression/small_iron_dust_hidden","progression/small_iron_dust_hidden_reverse",
                    "vanilla_bucket","vanilla_glowstone_dust","vanilla_gunpowder","vanilla_piston",
                    "vanilla_rail","vanilla_torch","progression/industrial_diamond_exchange",
                    "vanilla_sticky_piston" -> true;
            default -> false;
        };
    }

    public static boolean allowed(RecipeHolder<?> recipe) {
        var policy=RecipePolicy.current();
        String namespace=recipe.id().identifier().getNamespace();
        if (!(recipe.value() instanceof CraftingRecipe) && !namespace.equals("ic2")) return true;
        if (namespace.equals("ic2") && recipe.id().identifier().getPath().equals("special/foreign_copper"))
            return policy.crafting(namespace,"minecraft:copper_block");
        Holder<Item> fixed=null;
        for (var display : recipe.value().display()) {
            var item=switch (display.result()) {
                case SlotDisplay.ItemStackSlotDisplay result -> result.stack().item();
                case SlotDisplay.ItemSlotDisplay result -> result.item();
                default -> null;
            };
            if (item == null || item.value()==Items.AIR || fixed!=null && !fixed.equals(item)) return true;
            fixed=item;
        }
        return fixed==null || policy.crafting(namespace,BuiltInRegistries.ITEM.getKey(fixed.value()).toString());
    }
}
