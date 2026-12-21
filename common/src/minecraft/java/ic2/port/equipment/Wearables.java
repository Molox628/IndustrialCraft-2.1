package ic2.port.equipment;

import ic2.port.CannedFood;
import ic2.port.config.ExperimentalConfig;
import ic2.port.energy.EnergizedItem;
import ic2.port.materials.Radiation;
import ic2.port.generation.GeneratorEntity;
import java.util.List;
import java.util.EnumMap;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;

import static ic2.port.energy.EnergizedItem.charge;
import static ic2.port.energy.EnergizedItem.consume;

public final class Wearables extends ChargedGear {
    /** Instruments first check their own charge, then draw from a compatible pack on successful use. */
    public static boolean useInstrument(ItemStack stack, int amount, LivingEntity owner) {
        return amount > 0 && charge(stack) >= amount && useCharge(stack, amount, owner);
    }

    /** Replace the normal material bonus with each special item's Forge HUD value. */
    public static int displayedArmor(net.minecraft.world.entity.player.Player player) {
        int points = ExperimentalArmor.ordinaryPoints(player);
        for (var slot : EquipmentSlotGroup.ARMOR) {
            var stack = player.getItemBySlot(slot);
            if (stack.getItem() instanceof Hazmat hazmat && hazmat.slot == slot) points++;
            if (stack.getItem() instanceof Wearables piece && piece.gear.slot.name().equals(slot.name()))
                points += piece.gear.displayedArmor(charge(stack));
        }
        return points;
    }

    public static float absorb(LivingEntity entity, DamageSource source, float damage) {
        if (!(entity instanceof ServerPlayer) || damage <= 0 || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY))
            return damage;
        if (source.is(DamageTypeTags.BYPASSES_ARMOR)) return damage;
        EnumMap<Gear, Integer> available = null;
        EnumMap<Gear.Slot, Integer> hazmat = null;
        for (var slot : EquipmentSlotGroup.ARMOR) {
            ItemStack stack = entity.getItemBySlot(slot);
            if (stack.getItem() instanceof Wearables item && item.gear.suit() && slot.name().equals(item.gear.slot.name())) {
                if (available == null) available = new EnumMap<>(Gear.class);
                available.put(item.gear, charge(stack));
            } else if (stack.getItem() instanceof Hazmat suit && suit.slot == slot) {
                if (hazmat == null) hazmat = new EnumMap<>(Gear.Slot.class);
                hazmat.put(Gear.Slot.valueOf(slot.name()), stack.getMaxDamage() - stack.getDamageValue());
            }
        }
        if (available == null && hazmat == null) return damage;
        boolean shield = hazmat != null && Hazmat.sealedSource(entity, source);
        var hit = SuitProtection.apply(damage, false, shield,
                available == null ? java.util.Map.of() : available,
                hazmat == null ? java.util.Map.of() : hazmat);
        hit.drain().forEach((piece, cost) -> consume(entity.getItemBySlot(EquipmentSlot.valueOf(piece.slot.name())), cost));
        hit.wear().forEach((piece, cost) -> {
            var slot = EquipmentSlot.valueOf(piece.name());
            entity.getItemBySlot(slot).hurtAndBreak(cost, entity, slot);
        });
        return hit.remaining();
    }

    static Item create(Properties properties, Gear gear) {
        var slot = EquipmentSlot.valueOf(gear.slot.name());
        var asset = ResourceKey.create(EquipmentAssets.ROOT_ID, EquipmentContent.id(gear.asset));
        properties.attributes(ExperimentalArmor.modifiers(slot));
        properties.component(DataComponents.EQUIPPABLE,
                Equippable.builder(slot).setAsset(asset).setDamageOnHurt(false).build());
        if (gear.capacity() == 0) return new Item(properties) {
            @Override public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, EquipmentSlot worn) {
                if (worn == slot && owner instanceof ServerPlayer player) passive(gear, stack, level, player);
            }
        };
        return new Wearables(properties, gear);
    }

    private Wearables(Properties properties, Gear gear) { super(properties, gear); }

    private static void passive(Gear gear, ItemStack stack, ServerLevel level, ServerPlayer player) {
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (chest.isEmpty()) return;
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        double generated;
        if (gear == Gear.SOLAR_HELMET) {
            generated = GeneratorEntity.skyLight(level, player.blockPosition());
        } else {
            int x = (int)player.getX(), z = (int)player.getZ();
            int fromX = data.getIntOr("ic2X", x), fromZ = data.getIntOr("ic2Z", z);
            boolean walking = !player.isPassenger() && !player.isInWater();
            generated = walking ? PassiveGeneration.walking(fromX, fromZ, x, z) : 0;
            if (generated > 0 || !data.contains("ic2X") || !data.contains("ic2Z")
                    || !walking && (fromX != x || fromZ != z)) {
                CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
                    tag.putInt("ic2X", x);
                    tag.putInt("ic2Z", z);
                });
            }
        }
        if (generated <= 0 || !EnergizedItem.accepts(chest, Integer.MAX_VALUE, false)) return;
        double previous = data.getDoubleOr("ic2Fraction", 0);
        var output = PassiveGeneration.accumulate(previous, generated);
        if (output.whole() > 0) EnergizedItem.addCraftingCharge(chest, output.whole());
        if (output.remainder() != previous)
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
                if (output.remainder() > 0) tag.putDouble("ic2Fraction", output.remainder());
                else tag.remove("ic2Fraction");
            });
    }

    static ControlInput.Display display(ItemStack helmet) {
        var data = helmet.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return ControlInput.Display.of(data.getIntOr("HudMode", 0));
    }

    private void helmet(ServerPlayer player, ItemStack stack) {
        var input = Controls.state(player);
        if (Controls.toggle(stack, input.helmet(gear.suit()))) {
            if (Controls.mode(player)) {
                boolean enabled = mode(stack) != 1;
                mode(stack, enabled ? 1 : 0);
                player.sendOverlayMessage(Component.translatable(enabled ? "ic2.hud.vision.on" : "ic2.hud.vision.off"));
            } else {
                var next = display(stack).next();
                CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putShort("HudMode", (short)next.ordinal()));
                player.sendOverlayMessage(Component.translatable("ic2.hud." + next.name().toLowerCase(java.util.Locale.ROOT)));
            }
        }
        if (mode(stack) != 1 || !useCharge(stack, 1, player)) return;
        boolean bright = player.level().getMaxLocalRawBrightness(player.blockPosition()) > 8;
        player.removeEffect(bright ? MobEffects.NIGHT_VISION : MobEffects.BLINDNESS);
        player.addEffect(new MobEffectInstance(bright ? MobEffects.BLINDNESS : MobEffects.NIGHT_VISION,
                bright ? 100 : 300, 0, true, true));
    }

    private static void lifeSupport(ServerPlayer player, ItemStack stack) {
        if (player.getAirSupply() < 100 && consume(stack, 1000)) player.setAirSupply(player.getAirSupply() + 200);
        if (charge(stack) >= 1000 && player.getFoodData().needsFood()) {
            for (var held : player.getInventory().getNonEquipmentItems()) {
                if (!held.isEmpty() && held.getItem() instanceof CannedFood) {
                    if (CannedFood.feed(player, held)) consume(stack, 1000);
                    break;
                }
            }
        }
        // As in ItemArmorQuantumSuit, use the active-effect order when power is scarce.
        if (charge(stack) < 10_000) return;
        for (var active : List.copyOf(player.getActiveEffects())) {
            var effect = active.getEffect();
            int cost = effect.equals(MobEffects.WITHER) ? 25_000 :
                    effect.equals(MobEffects.POISON) || effect.equals(Radiation.effect()) ? 10_000 : 0;
            long price = (active.getAmplifier() + 1L) * cost;
            if (price > 0 && price <= charge(stack) && consume(stack, (int)price)) player.removeEffect(effect);
        }
    }

    private static void sprint(ServerPlayer player, ItemStack stack) {
        boolean sprint = ExperimentalConfig.flag("misc/quantumSpeedOnSprint", true)
                ? player.isSprinting() : Controls.boost(player);
        boolean water = player.isInWater();
        if (!sprint || !Controls.forward(player) || player.isPassenger() || !(player.onGround() || water)
                || charge(stack) < 1000) return;
        int previous = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getIntOr("speedTicker", 0);
        int next = ControlInput.nextSpeedTicker(previous);
        if (next == 0) consume(stack, 1000);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putByte("speedTicker", (byte) next));
        if (water && Controls.jump(player)) player.setDeltaMovement(player.getDeltaMovement().add(0, .1, 0));
        player.moveRelative(water ? .1f : .22f, new net.minecraft.world.phys.Vec3(0, 0, 1));
        player.syncVelocity = true;
    }

    private static void jump(ServerPlayer player, ItemStack stack) {
        var input = Controls.state(player);
        boolean ground = player.onGround();
        input.tickBoots(player.tickCount);
        boolean previous = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getBooleanOr("wasOnGround", true);
        if (previous != ground)
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putBoolean("wasOnGround", ground));
        boolean launch = previous && !ground;
        var motion = player.getDeltaMovement();
        if (ground || player.isInWater() || player.isPassenger() || motion.y < 0 ||
                !Controls.jump(player) || !Controls.boost(player)) {
            input.jumpCharge = 0;
            return;
        }
        if (launch && consume(stack, 4000)) {
            motion = motion.multiply(3.5, 1, 3.5);
            input.jumpCharge = 1;
        }
        if (input.jumpCharge < .001) return;
        player.setDeltaMovement(motion.add(0, input.jumpCharge * .3, 0));
        input.jumpCharge *= .75;
        player.syncVelocity = true;
    }

    @Override public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, EquipmentSlot slot) {
        if (!(owner instanceof ServerPlayer player) || slot == null || !slot.name().equals(gear.slot.name())) return;
        // Packs supply EU through ElectricItemManager.use. Holding an idle tool does not transfer EU.
        if (player.isSpectator() || !player.isAlive()) return;
        if (gear == Gear.QUANTUM_HELMET) lifeSupport(player, stack);
        if (gear.vision()) helmet(player, stack);
        if (gear == Gear.QUANTUM_CHESTPLATE) player.clearFire();
        if (gear == Gear.QUANTUM_LEGGINGS) sprint(player, stack);
        if (gear == Gear.QUANTUM_BOOTS) jump(player, stack);
    }
}
