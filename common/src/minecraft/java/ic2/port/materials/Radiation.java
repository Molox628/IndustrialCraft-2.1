package ic2.port.materials;

import ic2.port.equipment.Hazmat;
import ic2.port.equipment.NuclearExposure;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import ic2.port.audio.AudioContent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

public final class Radiation extends MobEffect {
    Radiation() { super(MobEffectCategory.HARMFUL,0x4e9331); }
    public static Holder<MobEffect> effect() {
        return BuiltInRegistries.MOB_EFFECT.get(Progression.id("radiation")).orElseThrow();
    }
    @Override public boolean shouldApplyEffectTickThisTick(int duration,int amplifier) {
        int period = 25 >> amplifier;
        return period == 0 || duration % period == 0;
    }
    @Override public boolean applyEffectTick(ServerLevel level,LivingEntity entity,int amplifier) {
        // Sealed clothing prevents new exposure. It does not cure an existing effect.
        entity.hurtServer(level,Hazmat.radiation(level),amplifier/100+.5f);
        return true;
    }
    /** Only an inventory tick on the actual outer item causes exposure. Do not traverse containers. */
    public static Item material(String name, Item.Properties properties) {
        var exposure = NuclearExposure.of(name);
        if (exposure == null) return new Item(properties);
        return new Item(properties) {
            @Override public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, EquipmentSlot slot) {
                expose(owner, exposure);
            }
        };
    }

    public static void expose(Entity owner, NuclearExposure exposure) {
        if (exposure == null || !(owner instanceof LivingEntity entity)
                || !entity.isAlive() || entity.isSpectator() || Hazmat.complete(entity)) return;
        var radiation = effect();
        var existing = entity.getEffect(radiation);
        if (existing != null && existing.getAmplifier() == exposure.amplifier
                && existing.getDuration() >= exposure.ticks) return;
        entity.addEffect(new MobEffectInstance(radiation, exposure.ticks, exposure.amplifier));
    }

    static final class Tablet extends Item {
        Tablet(Properties p) { super(p); }
        @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
            var exposure=player.getEffect(effect());
            if (exposure==null || exposure.getDuration()<20) return InteractionResult.PASS;
            if (!level.isClientSide()) {
                var stack=player.getItemInHand(hand);
                int seconds=exposure.getDuration()/20;
                int amount=Math.min(seconds,stack.getCount());
                player.removeEffect(effect());
                if (seconds>amount) player.addEffect(new MobEffectInstance(effect(),20*(seconds-amount)));
                stack.consume(amount,player);
                AudioContent.play(level, player.blockPosition(), "Tools/eat.ogg");
            }
            return InteractionResult.SUCCESS;
        }
    }
}
