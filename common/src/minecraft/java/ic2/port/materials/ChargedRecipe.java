package ic2.port.materials;

import ic2.port.energy.EnergizedItem;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.level.Level;

/** AdvRecipe copies the charge of one unit from each occupied slot, ignoring transfer rates. */
record ChargedRecipe(CraftingRecipe delegate) implements CraftingRecipe {
    static final RecipeSerializer<ChargedRecipe> SERIALIZER = wrapper(ShapedRecipe.SERIALIZER, ShapedRecipe.class);
    static final RecipeSerializer<ChargedRecipe> SHAPELESS = wrapper(ShapelessRecipe.SERIALIZER, ShapelessRecipe.class);
    // Legacy RecipeInputItemStack compared metadata with 0. Only the forge hammer
    // and cutter in ToolRecipe were OreDictionary catalysts accepting existing wear.
    private static final Set<String> PRISTINE = Set.of("ic2:treetap", "ic2:forge_hammer", "ic2:cutter",
            "ic2:wrench", "ic2:wrench_new", "ic2:rubber_boots", "ic2:hazmat_helmet", "minecraft:shears");

    private static <T extends CraftingRecipe> RecipeSerializer<ChargedRecipe> wrapper(RecipeSerializer<T> source, Class<T> type) {
        return new RecipeSerializer<>(source.codec().xmap(ChargedRecipe::new, recipe -> type.cast(recipe.delegate)),
                source.streamCodec().map(ChargedRecipe::new, recipe -> type.cast(recipe.delegate)));
    }

    public RecipeSerializer<ChargedRecipe> getSerializer() {
        return delegate instanceof ShapedRecipe ? SERIALIZER : SHAPELESS;
    }
    public boolean matches(CraftingInput input, Level level) {
        if (!delegate.matches(input, level)) return false;
        for (int slot=0; slot<input.size(); slot++) {
            var stack = input.getItem(slot);
            if (stack.isDamaged() && PRISTINE.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString())) return false;
        }
        return true;
    }
    public CraftingBookCategory category() { return delegate.category(); }
    public boolean showNotification() { return delegate.showNotification(); }
    public String group() { return delegate.group(); }
    public PlacementInfo placementInfo() { return delegate.placementInfo(); }
    public List<RecipeDisplay> display() { return delegate.display(); }
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) { return delegate.getRemainingItems(input); }

    @Override public ItemStack assemble(CraftingInput input) {
        var result = delegate.assemble(input);
        long charge = 0;
        for (int i = 0; i < input.size(); i++) {
            var stack = input.getItem(i);
            if (!stack.isEmpty()) charge += EnergizedItem.charge(stack.copyWithCount(1));
        }
        if (charge > 0) EnergizedItem.addCraftingCharge(result, charge);
        return result;
    }
}
