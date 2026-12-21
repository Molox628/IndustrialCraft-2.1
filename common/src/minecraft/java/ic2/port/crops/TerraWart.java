package ic2.port.crops;

import ic2.port.materials.Radiation;
import java.util.List;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;

/** ItemTerraWart is always edible, including at full hunger, and has no nutritional value. */
final class TerraWart extends Item {
    TerraWart(Properties properties) {
        super(properties.rarity(Rarity.RARE).food(new FoodProperties.Builder().alwaysEdible().build()));
    }

    @Override public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        if (!level.isClientSide()) {
            for (var effect : List.of(MobEffects.NAUSEA, MobEffects.MINING_FATIGUE, MobEffects.HUNGER,
                    MobEffects.SLOWNESS, MobEffects.WEAKNESS, MobEffects.BLINDNESS, MobEffects.POISON, MobEffects.WITHER))
                user.removeEffect(effect);
            var radiation = Radiation.effect();
            var exposure = user.getEffect(radiation);
            if (exposure != null && !exposure.isInfiniteDuration()) {
                user.removeEffect(radiation);
                if (exposure.getDuration() > 600)
                    user.addEffect(new MobEffectInstance(radiation, exposure.getDuration() - 600,
                            exposure.getAmplifier(), exposure.isAmbient(), exposure.isVisible(), exposure.showIcon()));
            }
        }
        return super.finishUsingItem(stack, level, user);
    }
}
