package ic2.port.logic;

import ic2.api.recipe.MachineRecipes;
import java.util.List;

public final class RecipeAccess implements MachineRecipes {
    private static Stack external(Recipes.Stack stack) {
        return stack == null ? null : new Stack(stack.id(),stack.count());
    }
    private static Recipes.Stack internal(Stack stack) {
        return stack == null ? null : new Recipes.Stack(stack.id(),stack.count());
    }
    @Override public List<Recipe> all() {
        return Recipes.all().stream().map(r -> new Recipe(r.machine(),r.mode(),external(r.input()),
                external(r.secondary()),r.outputs().stream().map(RecipeAccess::external).toList(),r.requirement())).toList();
    }
    @Override public void register(Recipe value) {
        if (!List.of("macerator","extractor","compressor","electric_furnace","metal_former","canner",
                "blast_furnace","ore_washing_plant","centrifuge","block_cutter").contains(value.machine()))
            throw new IllegalArgumentException("No recipe manager for " + value.machine());
        int limit = switch (value.machine()) {
            case "ore_washing_plant","centrifuge" -> 3;
            case "blast_furnace" -> 2;
            default -> 1;
        };
        if (value.outputs().size() > limit || value.secondary() != null && !value.machine().equals("canner"))
            throw new IllegalArgumentException("Unsupported slots for " + value.machine());
        Recipes.register(new Recipes.Recipe(value.machine(),value.mode(),internal(value.input()),internal(value.secondary()),
                value.outputs().stream().map(RecipeAccess::internal).toList(),value.requirement()));
    }
}
