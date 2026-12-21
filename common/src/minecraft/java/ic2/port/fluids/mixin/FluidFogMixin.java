package ic2.port.fluids.mixin;

import ic2.port.fluids.FluidContent;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** IC2.onViewRenderFogColors and the density curve converted to a linear fog distance. */
@Mixin(FogRenderer.class)
abstract class FluidFogMixin {
    @Inject(method = "setupFog", at = @At("RETURN"))
    private void ic2$fluidFog(Camera camera, int range, DeltaTracker delta, float darkness, ClientLevel level,
                              boolean boss, CallbackInfoReturnable<FogData> result) {
        if (level == null) return;
        var pos = camera.blockPosition();
        var state = level.getFluidState(pos);
        var kind = FluidContent.kind(state.getType());
        if (kind == null || camera.position().y >= pos.getY() + state.getHeightForCamera(level, pos)) return;
        var fog = result.getReturnValue();
        int rgb = kind.color;
        fog.color.set((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, fog.color.w);
        if (kind.fogDensity() > 0) {
            // Match exp(-density * d) == 0.5 at half the linear range.
            float end = (float) (2 * Math.log(2) / kind.fogDensity());
            fog.environmentalStart = 0;
            fog.environmentalEnd = Math.min(fog.environmentalEnd, end);
            fog.skyEnd = Math.min(fog.skyEnd, end);
            fog.cloudEnd = Math.min(fog.cloudEnd, end);
        }
    }
}
