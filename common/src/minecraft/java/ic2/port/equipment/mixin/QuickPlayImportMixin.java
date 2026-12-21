package ic2.port.equipment.mixin;

import ic2.port.assets.GameData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.quickplay.QuickPlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(QuickPlay.class)
abstract class QuickPlayImportMixin {
    @Inject(method = "connect", at = @At("HEAD"), cancellable = true)
    private static void ic2$requireData(CallbackInfo ci) {
        if (!GameData.ready()) {
            Minecraft.getInstance().gui.setScreen(new TitleScreen());
            ci.cancel();
        }
    }
}
