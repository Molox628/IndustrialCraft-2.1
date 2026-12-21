package ic2.port.materials;

import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.level.Level;

/** IC2's forge hammer and cable cutter take one point of damage per operation. */
record ToolRecipe(ShapelessRecipe recipe) implements CraftingRecipe {
    static final RecipeSerializer<ToolRecipe> SERIALIZER = new RecipeSerializer<>(
            ShapelessRecipe.MAP_CODEC.xmap(ToolRecipe::new, ToolRecipe::recipe),
            ShapelessRecipe.STREAM_CODEC.map(ToolRecipe::new, ToolRecipe::recipe));

    public RecipeSerializer<ToolRecipe> getSerializer() { return SERIALIZER; }
    public CraftingBookCategory category() { return recipe.category(); }
    public boolean matches(CraftingInput input, Level level) { return recipe.matches(input, level); }
    public ItemStack assemble(CraftingInput input) { return recipe.assemble(input); }
    public boolean showNotification() { return recipe.showNotification(); }
    public String group() { return recipe.group(); }
    public PlacementInfo placementInfo() { return recipe.placementInfo(); }
    public List<RecipeDisplay> display() { return recipe.display(); }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        var result = recipe.getRemainingItems(input);
        for (int i = 0; i < input.size(); i++) {
            var stack = input.getItem(i);
            if (!(stack.getItem() instanceof MaterialContent.CraftingTool)) continue;
            var tool = stack.copyWithCount(1);
            if (tool.getDamageValue() + 1 < tool.getMaxDamage()) {
                tool.setDamageValue(tool.getDamageValue() + 1);
                result.set(i, tool);
            }
        }
        return result;
    }
}
