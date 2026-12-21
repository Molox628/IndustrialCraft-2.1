package ic2probe;

import ic2.port.config.RecipeSettings;
import java.util.List;
import net.minecraft.world.item.crafting.RecipeHolder;

/** Optional test adapter. The distributed mod only uses the public JEI plugin API. */
final class RecipeViewerProbe {
    private RecipeViewerProbe() {}

    static void verify() throws ReflectiveOperationException {
        if (!Boolean.getBoolean("ic2.checkSecrets")) return;
        Object runtime=Class.forName("mezz.jei.common.Internal").getMethod("getJeiRuntime").invoke(null);
        Object manager=Class.forName("mezz.jei.api.runtime.IJeiRuntime").getMethod("getRecipeManager").invoke(runtime);
        Object crafting=Class.forName("mezz.jei.api.constants.RecipeTypes").getField("CRAFTING").get(null);
        var api=Class.forName("mezz.jei.api.recipe.IRecipeManager");
        var lookup=api.getMethod("createRecipeLookup",Class.forName("mezz.jei.api.recipe.types.IRecipeType"));
        var type=Class.forName("mezz.jei.api.recipe.IRecipeLookup");
        var all=type.getMethod("includeHidden").invoke(lookup.invoke(manager,crafting));
        var hidden=rows(type.getMethod("get").invoke(all));
        var visible=rows(type.getMethod("get").invoke(lookup.invoke(manager,crafting)));
        var expected=Boolean.getBoolean("ic2.showSecrets") ? 11 : 0;
        long number=hidden.stream().filter(RecipeSettings::secret).count();
        long shown=visible.stream().filter(RecipeSettings::secret).count();
        boolean publicEntries=visible.stream().anyMatch(h -> h.id().identifier().toString().equals("ic2:generator"));
        if (number!=11 || shown!=expected || !publicEntries)
            throw new AssertionError("JEI total="+number+" visible="+shown+" expected="+expected+" generator="+publicEntries);
        System.out.println("IC2_JEI_PASS total="+number+" visible="+shown+" generator="+publicEntries);
    }

    @SuppressWarnings("unchecked")
    private static List<RecipeHolder<?>> rows(Object stream) {
        return ((java.util.stream.Stream<RecipeHolder<?>>)stream).toList();
    }
}
