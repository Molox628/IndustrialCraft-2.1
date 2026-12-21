package ic2.port.equipment.mixin;

import dev.architectury.hooks.PackRepositoryHooks;
import ic2.port.assets.GameData;
import ic2.port.config.ImportedRecipes;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPacksSource.class)
abstract class ServerRecipePackMixin {
    @Inject(method = "createPackRepository(Ljava/nio/file/Path;Lnet/minecraft/world/level/validation/DirectoryValidator;)Lnet/minecraft/server/packs/repository/PackRepository;",
            at = @At("RETURN"))
    private static void ic2$recipes(CallbackInfoReturnable<PackRepository> result) {
        PackRepositoryHooks.addSource(result.getReturnValue(), output -> {
            if (GameData.ready()) output.accept(ImportedRecipes.create());
        });
    }
}
