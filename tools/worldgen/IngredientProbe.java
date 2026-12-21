package ic2test.world;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;

/** Isolated recipe queries only. No items go to the survival player's inventory. */
final class IngredientProbe {
    static void verify(ServerLevel level) throws IOException {
        var cases=Files.readAllLines(Path.of("ingredients.scratch"));
        var results=new ArrayList<String>();
        results.add("key\tfamily\tslot\tdamage\texpected\ttarget\tcount\tgrid\tactual\tpass");
        int failed=0;
        for (var test:cases) {
            var row=test.split("\t");
            var stacks=new ArrayList<ItemStack>();
            for (var name:row[7].split(",")) {
                if (name.equals("-")) {
                    stacks.add(ItemStack.EMPTY);
                    continue;
                }
                var stack=new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(name)));
                if (stack.isEmpty()) throw new AssertionError("Unknown ingredient "+name);
                stacks.add(stack);
            }
            var selected=stacks.get(Integer.parseInt(row[2]));
            int wear=Integer.parseInt(row[3]);
            selected.setDamageValue(wear);
            if (selected.getDamageValue()!=wear) throw new AssertionError("Invalid wear sample "+test);
            var input=CraftingInput.of(3,3,stacks);
            var recipe=level.recipeAccess().getRecipeFor(RecipeType.CRAFTING,input,level);
            boolean expected=Boolean.parseBoolean(row[4]);
            boolean pass=recipe.isPresent()==expected;
            String actual="-";
            if (recipe.isPresent()) {
                var value=recipe.get().value();
                var result=value.assemble(input);
                actual=NaturalProgression.id(result)+"*"+result.getCount();
                pass&=actual.equals(row[5]+"*"+row[6]);
                if ("catalyst".equals(row[1])) {
                    var rest=value.getRemainingItems(input);
                    var returned=rest.stream().filter(stack->!stack.isEmpty()).toList();
                    pass&=returned.size()==1 && returned.getFirst().is(selected.getItem())
                        && returned.getFirst().getDamageValue()==wear+1 && returned.getFirst().getCount()==1;
                }
            }
            if (!pass) failed++;
            results.add(test+"\t"+actual+"\t"+pass);
        }
        Files.write(Path.of("late-ingredients.tsv"),results);
        if (failed!=0 || cases.isEmpty()) throw new AssertionError(failed+" / "+cases.size()+" ingredient differences");
        System.out.println("IC2_INGREDIENTS_PASS "+cases.size());
    }
}
