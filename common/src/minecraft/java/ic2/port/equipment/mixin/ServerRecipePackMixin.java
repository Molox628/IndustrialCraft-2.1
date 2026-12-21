package ic2.port.equipment.mixin;

import ic2.port.assets.GameData;
import ic2.port.config.ImportedRecipes;
import java.util.function.Consumer;
import net.minecraft.server.packs.repository.BuiltInPackSource;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.ServerPacksSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BuiltInPackSource.class)
abstract class ServerRecipePackMixin {
    // CreateWorldScreen builds a repository directly, without calling createPackRepository.
    // Register at discovery so fresh worlds and existing saves see the same required pack.
    @Inject(method = "loadPacks", at = @At("RETURN"))
    private void ic2$recipes(Consumer<Pack> output, CallbackInfo ci) {
        if ((Object) this instanceof ServerPacksSource && GameData.ready()) {
            output.accept(ImportedRecipes.create());
        }
    }
}
