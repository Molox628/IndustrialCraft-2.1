package ic2.port.matter;

import ic2.port.logic.Recipes;
import ic2.port.logic.UuIndex;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;

/** Compute values for this server's crafting and smelting recipes on demand, also after a reload. */
final class WorldIndex {
    // getRecipes() may return a new view for each call. Minecraft installs a new manager
    // with each successful data pack reload. The index contains only item ids and prices.
    private static final Map<RecipeManager, UuIndex> INDEXES = new WeakHashMap<>();

    static synchronized UuIndex get(ServerLevel level) {
        return INDEXES.computeIfAbsent(level.getServer().getRecipeManager(), manager -> build(level, manager));
    }

    private static UuIndex build(ServerLevel level, RecipeManager manager) {
        UuIndex result = new UuIndex(!level.getServer().isDedicatedServer(), (item,tag) -> {
            var key = Identifier.tryParse(tag);
            return key != null && BuiltInRegistries.ITEM.getOptional(Identifier.parse(item))
                    .map(i -> i.getDefaultInstance().is(TagKey.create(Registries.ITEM,key))).orElse(false);
        });
        var context = SlotDisplayContext.fromLevel(level);
        for (var entry : manager.getRecipes()) {
            var recipe = entry.value();
            if (!(recipe instanceof CraftingRecipe || recipe instanceof SmeltingRecipe) || recipe.isSpecial()) continue;
            var inputs = new ArrayList<UuIndex.Ingredient>();
            for (var ingredient : recipe.placementInfo().ingredients()) {
                var options = ingredient.items().map(holder -> BuiltInRegistries.ITEM.getKey(holder.value()).toString()).toList();
                if (options.isEmpty()) {
                    inputs.clear();
                    break;
                }
                inputs.add(new UuIndex.Ingredient(options, 1));
            }
            if (inputs.isEmpty()) continue;
            for (var display : recipe.display()) {
                var stack = display.result().resolveForFirstStack(context);
                if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty()) continue;
                String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                String namespace=entry.id().identifier().getNamespace();
                if ((namespace.equals("minecraft") || namespace.equals("ic2")) && result.hasLegacyEntry(id)) continue;
                result.add(inputs, new Recipes.Stack(id, stack.getCount()), recipe instanceof SmeltingRecipe ? 14 : 1);
            }
        }
        result.resolve();
        return result;
    }

    private WorldIndex() {}
}
