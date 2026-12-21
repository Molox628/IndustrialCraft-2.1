package ic2.port.equipment.mixin;

import ic2.port.boats.IndustrialBoat;
import net.minecraft.core.Holder;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Keep AbstractBoat's three surface tests in agreement. Only the predicate changes,
 * so vanilla still samples the true fluid's height, source state and current.
 */
@Mixin(AbstractBoat.class)
abstract class BoatFluidMixin {
    @Group(name = "ic2$boatFluid", min = 3, max = 3)
    @Redirect(method = {"getWaterLevelAbove", "checkInWater", "isUnderwater"}, require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/material/FluidState;is(Lnet/minecraft/tags/TagKey;)Z"))
    private boolean ic2$canFloat(FluidState fluid, TagKey<Fluid> tag) {
        return fluid.is(tag) || tag == FluidTags.WATER && (Object)this instanceof IndustrialBoat boat
                && boat.additionalSurface(fluid.typeHolder());
    }

    // NeoForge replaces FluidState.is(WATER) with its supportsBoating hook.
    @Group(name = "ic2$boatFluid", min = 3, max = 3)
    @ModifyArg(method = {"getWaterLevelAbove", "checkInWater", "isUnderwater"}, require = 0, index = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/vehicle/boat/AbstractBoat;canBoatInFluid(Lnet/minecraft/core/Holder;)Z"))
    private Holder<Fluid> ic2$boatFluid(Holder<Fluid> fluid) {
        return (Object)this instanceof IndustrialBoat boat && boat.additionalSurface(fluid)
                ? Fluids.WATER.builtInRegistryHolder() : fluid;
    }

    // Animate and interpolate the legacy 0.04-radian stroke. Trigger the splash once per stroke.
    @ModifyConstant(method = {"tick", "getRowingTime"}, constant = @Constant(floatValue = .3926991F))
    private float ic2$stroke(float vanilla) {
        return (Object)this instanceof IndustrialBoat ? IndustrialBoat.STROKE : vanilla;
    }
}
