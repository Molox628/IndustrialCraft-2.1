package ic2.port.equipment.mixin;

import ic2.port.boats.IndustrialBoat;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.LavaFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The passenger's feet extend below the boat. 26.4 clips the passenger's fluid box at the gunwale,
 * but LavaFluid applies its contact effects from a separate sweep of the full body. Preserve the
 * freeze reset and suppress ignition and damage only while the electric hull is above this surface.
 */
@Mixin(LavaFluid.class)
abstract class ElectricHullMixin {
    @Inject(method = "entityInside", cancellable = true, at = @At(value = "INVOKE", ordinal = 0, shift = At.Shift.AFTER,
            target = "Lnet/minecraft/world/entity/InsideBlockEffectApplier;apply(Lnet/minecraft/world/entity/InsideBlockEffectType;)V"))
    private void ic2$protectRider(Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects,
                                  CallbackInfo callback) {
        if (!entity.isPassenger() || !(entity.getRootVehicle() instanceof IndustrialBoat boat)
                || !boat.electric() || boat.isUnderWater()) return;
        double surface = pos.getY() + level.getFluidState(pos).getHeight(level, pos);
        if (surface > boat.getY() && surface <= boat.getBoundingBox().maxY) callback.cancel();
    }
}
