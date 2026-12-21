package ic2test.world;

import ic2.port.config.OreNames;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;

/** Verify replacements through the loaded recipe manager instead of comparing JSON. */
final class OreProbe {
    private static net.minecraft.world.item.crafting.RecipeManager previous;
    static boolean verify(ServerLevel level) throws IOException {
        var manager=level.recipeAccess();
        if (manager==previous) return false;
        previous=manager;
        boolean disabled=Files.exists(Path.of("disabled.scratch"));
        var copper=ResourceKey.create(Registries.RECIPE,Identifier.parse("ic2:special/foreign_copper"));
        var special=manager.byKey(copper);
        if (special.isPresent()==disabled || manager.getLearnableRecipes().stream().anyMatch(r -> r.id().equals(copper)))
            throw new AssertionError("Foreign copper lookup/learnable list");
        if (!disabled && !special.get().value().isSpecial()) throw new AssertionError("Duplicate ordinary copper recipe");
        manager.listDisplaysForRecipe(copper,d->{ throw new AssertionError("Foreign copper visible in book"); });

        var results=new ArrayList<String>();
        results.add("legacy\tore\ttag\tgrid\ttarget\texpected\tmatched\tpass");
        int failed=0;
        for (var line:Files.readAllLines(Path.of("ore.scratch"))) {
            var row=line.split("\t");
            if (!OreNames.commonTag(row[1]).equals(row[2])) throw new AssertionError("Tag for "+row[1]);
            var items=new ArrayList<ItemStack>();
            for (var key:row[3].split(",")) {
                if (key.equals("-")) items.add(ItemStack.EMPTY);
                else {
                    var item=new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(key)));
                    if (item.isEmpty()) throw new AssertionError("Unknown "+key);
                    items.add(item);
                }
            }
            var input=CraftingInput.of(3,3,items);
            var recipe=manager.getRecipeFor(RecipeType.CRAFTING,input,level);
            boolean pass=recipe.isPresent()==Boolean.parseBoolean(row[5]);
            String found="-";
            if (recipe.isPresent()) {
                var match=recipe.get();
                var out=match.value().assemble(input);
                found=match.id().identifier().toString();
                pass&=(NaturalProgression.id(out)+"*"+out.getCount()).equals(row[4]);
                if (row[0].equals("vanilla")) pass&=found.startsWith("minecraft:");
                if (row[0].equals("ic2:90")) pass&=match.id().equals(copper);
            }
            if (row[0].equals("vanilla") && !disabled)
                pass&=!((net.minecraft.world.item.crafting.CraftingRecipe)special.get().value()).matches(input,level);
            if (!pass) failed++;
            results.add(line+"\t"+found+"\t"+pass);
        }
        Files.write(Path.of("ore-results.tsv"),results);
        if (failed>0 || results.size()<=1) throw new AssertionError(failed+" of "+(results.size()-1)+" OreDictionary grids");
        return true;
    }
}
