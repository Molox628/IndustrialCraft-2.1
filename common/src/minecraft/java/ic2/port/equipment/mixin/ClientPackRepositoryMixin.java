package ic2.port.equipment.mixin;

import dev.architectury.hooks.PackRepositoryHooks;
import ic2.port.client.ClientAssets;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.repository.PackRepository;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Install the resource source before the first client scan. Never touch server data packs. */
@Mixin(PackRepository.class)
abstract class ClientPackRepositoryMixin {
    @Unique private boolean ic2$registered;

    @Inject(method = "reload()V", at = @At("HEAD"))
    private void ic2$registerResources(CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || ic2$registered || mc.getResourcePackRepository() != (Object) this) return;
        ic2$registered = true;
        PackRepositoryHooks.addSource((PackRepository) (Object) this, ClientAssets::discover);
    }
}
