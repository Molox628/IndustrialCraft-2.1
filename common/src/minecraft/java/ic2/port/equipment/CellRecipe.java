package ic2.port.equipment;

import java.util.List;
import java.util.Set;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.level.Level;

/** Restore ItemIC2FluidContainer's crafting remainder for a 1000 mB fluid input. */
record CellRecipe(CraftingRecipe delegate) implements CraftingRecipe {
    static final RecipeSerializer<CellRecipe> SHAPED = wrapper(ShapedRecipe.SERIALIZER, ShapedRecipe.class);
    static final RecipeSerializer<CellRecipe> SHAPELESS = wrapper(ShapelessRecipe.SERIALIZER, ShapelessRecipe.class);
    private static final Set<Identifier> FILLED = Set.of(EquipmentContent.id("water_cell"),
            EquipmentContent.id("lava_cell"), EquipmentContent.id("coolant_cell"));

    private static <T extends CraftingRecipe> RecipeSerializer<CellRecipe> wrapper(RecipeSerializer<T> source, Class<T> type) {
        return new RecipeSerializer<>(source.codec().xmap(CellRecipe::new, cell -> type.cast(cell.delegate)),
                source.streamCodec().map(CellRecipe::new, cell -> type.cast(cell.delegate)));
    }

    @Override public RecipeSerializer<CellRecipe> getSerializer() {
        return delegate instanceof ShapedRecipe ? SHAPED : SHAPELESS;
    }

    @Override public CraftingBookCategory category() { return delegate.category(); }
    @Override public boolean matches(CraftingInput input, Level level) { return delegate.matches(input, level); }
    @Override public ItemStack assemble(CraftingInput input) { return delegate.assemble(input); }
    @Override public boolean showNotification() { return delegate.showNotification(); }
    @Override public String group() { return delegate.group(); }
    @Override public PlacementInfo placementInfo() { return delegate.placementInfo(); }
    @Override public List<RecipeDisplay> display() { return delegate.display(); }

    @Override public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        var result = delegate.getRemainingItems(input);
        for (int slot = 0; slot < input.size(); slot++) {
            var stack = input.getItem(slot);
            if (!stack.isEmpty() && FILLED.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()))) {
                var empty = BuiltInRegistries.ITEM.getValue(EquipmentContent.id("fluid_cell"));
                result.set(slot, stack.transmuteCopy(empty, 1));
            }
        }
        return result;
    }
}
