package ic2.port.equipment.mixin;

import ic2.port.equipment.MiningDrill;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Apply ItemDrill's multipliers to the tool speed before vanilla adds bonuses and penalties.
 * NeoForge moves this calculation into its BlockPos overload. The first float store marks both. */
@Mixin(Player.class)
abstract class DrillSpeedMixin {
    @ModifyVariable(method = "getDestroySpeed*", at = @At(value = "STORE", ordinal = 0), ordinal = 0)
    private float ic2$drillSpeed(float speed) {
        Player player = (Player)(Object)this;
        if (!(player.getMainHandItem().getItem() instanceof MiningDrill)) return speed;
        if (!player.onGround()) speed *= 5;
        if (player.isEyeInFluid(FluidTags.WATER) && player.getAttributeValue(Attributes.SUBMERGED_MINING_SPEED) < 1)
            speed *= 5;
        return speed;
    }
}
