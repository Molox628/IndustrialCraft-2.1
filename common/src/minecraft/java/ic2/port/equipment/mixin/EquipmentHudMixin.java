package ic2.port.equipment.mixin;

import ic2.port.equipment.Wearables;
import ic2.port.materials.Radiation;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Reuse the standard armour sprites, layout and visibility rules on both loaders. */
@Mixin(Hud.class)
abstract class EquipmentHudMixin {
    // IC2Potion.setIconIndex(6, 0) selected the vanilla poison icon.
    @Inject(method = "getMobEffectSprite", at = @At("HEAD"), cancellable = true)
    private static void ic2$radiation(Holder<MobEffect> effect, CallbackInfoReturnable<Identifier> result) {
        if (effect.value() instanceof Radiation) result.setReturnValue(Hud.getMobEffectSprite(MobEffects.POISON));
    }

    @Redirect(method = "extractArmor", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;getArmorValue()I"))
    private static int ic2$poweredArmor(Player player) {
        return Wearables.displayedArmor(player);
    }

    @Dynamic("NeoForge measures the armour row separately for other left-hand overlays.")
    @Redirect(method = "extractArmorLevel", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;getArmorValue()I"))
    private int ic2$reserveArmorRow(Player player) {
        return Wearables.displayedArmor(player);
    }
}
