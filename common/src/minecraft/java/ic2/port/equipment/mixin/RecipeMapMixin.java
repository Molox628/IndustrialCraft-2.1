package ic2.port.equipment.mixin;

import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableMultimap;
import java.util.Collection;
import ic2.port.config.RecipeSettings;
import ic2.port.logic.RecipePolicy;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeMap;
import net.minecraft.world.item.crafting.RecipeType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RecipeManager.class)
abstract class RecipeMapMixin {
    @Mutable @Final @Shadow private RecipeMap recipes;
    @Mutable @Final @Shadow private Collection<RecipeHolder<?>> learnableRecipes;

    // Tags have to be bound before reading recipe displays. Rebuild both lookups and the
    // learnable list before vanilla generates recipe-book entries and the loader sorts recipes.
    @Inject(method="finalizeRecipeLoading", at=@At("HEAD"))
    private void ic2$filter(CallbackInfo ci) {
        learnableRecipes=learnableRecipes.stream().filter(entry -> !RecipeSettings.secret(entry)).toList();
        if (!RecipePolicy.current().configured()) return;
        var original=recipes.values();
        var types=ImmutableMultimap.<RecipeType<?>,RecipeHolder<?>>builder();
        var ids=ImmutableMap.<ResourceKey<Recipe<?>>,RecipeHolder<?>>builder();
        boolean changed=false;
        for (var recipe : original) {
            if (!RecipeSettings.allowed(recipe)) {
                changed=true;
                continue;
            }
            types.put(recipe.value().getType(),recipe);
            ids.put(recipe.id(),recipe);
        }
        if (!changed) return;
        recipes=RecipeMapFactory.ic2$newMap(types.build(),ids.build());
        learnableRecipes=learnableRecipes.stream().filter(entry -> recipes.byKey(entry.id())!=null).toList();
    }

    // Keep every craftable recipe in the manager and filter only the book's display list.
    @ModifyVariable(method="unpackRecipeInfo",at=@At("HEAD"),argsOnly=true)
    private static Iterable<RecipeHolder<?>> ic2$publicEntries(Iterable<RecipeHolder<?>> source) {
        return java.util.stream.StreamSupport.stream(source.spliterator(),false)
                .filter(entry -> !RecipeSettings.secret(entry)).toList();
    }
}
