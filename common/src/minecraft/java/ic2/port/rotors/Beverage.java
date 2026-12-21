package ic2.port.rotors;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import static net.minecraft.world.effect.MobEffects.*;

final class Beverage extends Item {
    private static final int[] DURATION = {300, 600, 900, 1200, 1600, 2000, 2400};
    private static final float[] INTENSITY = {.4f, .75f, 1f, 1.5f, 2f};
    private final int kind;
    Beverage(Properties properties, int kind) { super(properties); this.kind = kind; }

    @Override public Component getName(ItemStack stack) {
        if (kind>=5) return super.getName(stack);
        var data=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        int body=Math.clamp(data.getIntOr("body",3),0,6);
        int alcohol=Math.clamp(data.getIntOr("alcohol",3),0,6);
        var name=Component.empty();
        if (body!=3) name.append(Component.translatable("brew.ic2.body."+body)).append(" ");
        if (alcohol!=3) name.append(Component.translatable("brew.ic2.hops."+alcohol)).append(" ");
        return name.append(super.getName(stack));
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        player.startUsingItem(hand);
        return InteractionResult.SUCCESS;
    }
    @Override public int getUseDuration(ItemStack stack, LivingEntity entity) { return 32; }
    @Override public ItemUseAnimation getUseAnimation(ItemStack stack) { return ItemUseAnimation.DRINK; }
    @Override public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        if (!level.isClientSide()) {
            var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            if (kind == 5 || kind == 6 && data.getIntOr("progress", 100) < 100) {
                switch (level.getRandom().nextInt(6)) {
                    case 1 -> user.addEffect(new MobEffectInstance(NAUSEA, 1200));
                    case 2 -> user.addEffect(new MobEffectInstance(BLINDNESS, 2400));
                    case 3 -> user.addEffect(new MobEffectInstance(POISON, 2400));
                    case 4 -> user.addEffect(new MobEffectInstance(POISON, 200, 2));
                    case 5 -> user.addEffect(new MobEffectInstance(INSTANT_DAMAGE, 1, level.getRandom().nextInt(4)));
                    default -> {}
                }
            } else if (kind == 6) {
                amplify(user, FIRE_RESISTANCE, 0, 2, 600);
                int previous = amplify(user, RESISTANCE, 2, 2, 600);
                if (previous >= 0) amplify(user, BLINDNESS, 0, 2, 600);
                if (previous >= 1) amplify(user, NAUSEA, 0, 2, 600);
            } else {
                int body = Math.clamp(data.getIntOr("body", 3), 0, 6);
                int alcohol = Math.clamp(data.getIntOr("alcohol", 3), 0, 6);
                if (user instanceof Player player) player.getFoodData().eat(6 - alcohol, body * .15f);
                float intensity = INTENSITY[kind];
                int max = (int)(intensity * alcohol * .5f);
                int duration = DURATION[body];
                int old = amplify(user, MINING_FATIGUE, max, intensity, duration);
                if (old >= 0) amplify(user, STRENGTH, max, intensity, duration);
                if (old >= 1) amplify(user, SLOWNESS, max / 2, intensity, duration);
                if (old >= 2) amplify(user, RESISTANCE, max - 1, intensity, duration);
                if (old >= 3) amplify(user, NAUSEA, 0, intensity, duration);
                if (old >= 4) user.addEffect(new MobEffectInstance(INSTANT_DAMAGE, 1, level.getRandom().nextInt(3)));
            }
        }
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse("ic2:empty_mug")).orElseThrow());
    }
    private static int amplify(LivingEntity user, Holder<MobEffect> effect, int max, float intensity, int duration) {
        var old = user.getEffect(effect);
        int level = old == null ? -1 : old.getAmplifier();
        if (old != null) duration = old.getDuration() + Math.clamp((int)(duration * (1f + intensity * 2f)
                - old.getDuration()) / 2, 0, duration);
        user.addEffect(new MobEffectInstance(effect, duration, level < max || level < 0 ? level + 1 : level));
        return level;
    }
}
