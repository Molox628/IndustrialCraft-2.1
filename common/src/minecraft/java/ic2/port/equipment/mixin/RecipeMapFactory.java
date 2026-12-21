package ic2.port.equipment.mixin;

import com.google.common.collect.Multimap;
import java.util.Map;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeMap;
import net.minecraft.world.item.crafting.RecipeType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(RecipeMap.class)
public interface RecipeMapFactory {
    @Invoker("<init>")
    static RecipeMap ic2$newMap(Multimap<RecipeType<?>,RecipeHolder<?>> types,
                                Map<ResourceKey<Recipe<?>>,RecipeHolder<?>> ids) {
        throw new AssertionError();
    }
}
