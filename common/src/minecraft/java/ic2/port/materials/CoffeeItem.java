package ic2.port.materials;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.Level;

/** ItemMug's three grades, cumulative caffeine effects and empty mug return. */
final class CoffeeItem extends Item {
    private final int limit;
    CoffeeItem(Properties properties, int limit) {
        super(properties.stacksTo(1));
        this.limit = limit;
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        player.startUsingItem(hand);
        return InteractionResult.SUCCESS;
    }
    @Override public int getUseDuration(ItemStack stack, LivingEntity entity) { return 32; }
    @Override public ItemUseAnimation getUseAnimation(ItemStack stack) { return ItemUseAnimation.DRINK; }

    @Override public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        if (!(user instanceof Player)) return stack;
        if (!level.isClientSide()) {
            int peak = Math.max(amplify(user, MobEffects.SPEED), amplify(user, MobEffects.HASTE));
            if (limit == 6) peak -= 2;
            if (peak >= 3) user.addEffect(new MobEffectInstance(MobEffects.NAUSEA, (peak - 2) * 200));
            if (peak >= 4) user.addEffect(new MobEffectInstance(MobEffects.INSTANT_DAMAGE, 1, peak - 3));
        }
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse("ic2:empty_mug")).orElseThrow());
    }

    private int amplify(LivingEntity entity, Holder<MobEffect> effect) {
        var old = entity.getEffect(effect);
        int duration = old == null ? 300 : old.getDuration() + (limit == 1 ? 600 : 1200);
        int level = old == null ? 0 : old.getAmplifier() + (old.getAmplifier() < limit ? 1 : 0);
        entity.addEffect(new MobEffectInstance(effect, duration, level));
        return old == null ? 1 : level;
    }
}
