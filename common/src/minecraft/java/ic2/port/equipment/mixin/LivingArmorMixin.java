package ic2.port.equipment.mixin;

import ic2.port.equipment.Hazmat;
import ic2.port.equipment.Wearables;
import ic2.port.equipment.JetpackAttachment;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Forge 2859 deducted special armour before passing the remaining hit to vanilla armour. */
@Mixin(LivingEntity.class)
abstract class LivingArmorMixin {
    @Inject(method = "tick()V", at = @At("HEAD"))
    private void ic2$jetpack(CallbackInfo callback) {
        if ((Object)this instanceof ServerPlayer player) JetpackAttachment.tick(player);
    }

    @Inject(method = "causeFallDamage(DFLnet/minecraft/world/damagesource/DamageSource;)Z", cancellable = true,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;calculateFallDamage(DF)I"))
    private void ic2$cushion(double distance, float multiplier, DamageSource source,
                             CallbackInfoReturnable<Boolean> result) {
        if (Hazmat.cushion((LivingEntity)(Object)this, distance, source)) result.setReturnValue(false);
    }

    @Inject(method = "onEquippedItemBroken", at = @At("RETURN"))
    private void ic2$recoverJetpack(ItemStack broken, EquipmentSlot slot, CallbackInfo callback) {
        if (slot == EquipmentSlot.CHEST && (Object)this instanceof ServerPlayer player)
            JetpackAttachment.recover(player, broken);
    }

    @ModifyVariable(method = "getDamageAfterArmorAbsorb(Lnet/minecraft/world/damagesource/DamageSource;F)F",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private float ic2$absorb(float damage, DamageSource source, float original) {
        return Wearables.absorb((LivingEntity)(Object)this, source, damage);
    }
}
