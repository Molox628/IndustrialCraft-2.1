package ic2.port.equipment;

import ic2.port.energy.EnergizedItem;
import ic2.port.fluids.FluidContent;
import ic2.port.fluids.FluidKind;
import ic2.port.fluids.NativeCells;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.Equippable;

import static net.minecraft.world.entity.EquipmentSlot.*;

/** The hazmat suit has a special Forge wear cost plus regular wear on the remaining hit. */
public final class Hazmat extends Item {
    private static final EquipmentSlot[] SLOTS = {FEET, LEGS, CHEST, HEAD};
    private static final ResourceKey<DamageType> RADIATION = ResourceKey.create(Registries.DAMAGE_TYPE,
            EquipmentContent.id("radiation"));
    private static final ResourceKey<DamageType> ELECTRICITY = ResourceKey.create(Registries.DAMAGE_TYPE,
            EquipmentContent.id("electricity"));
    final EquipmentSlot slot;

    public static DamageSource radiation(ServerLevel level) {
        return new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(RADIATION));
    }

    public static DamageSource electricity(ServerLevel level) {
        return new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(ELECTRICITY));
    }

    public Hazmat(Properties properties, ArmorMaterial material, ArmorType type) {
        super(properties.humanoidArmor(material, type).durability(64)
                .attributes(ExperimentalArmor.modifiers(type.getSlot()))
                .component(DataComponents.EQUIPPABLE, Equippable.builder(type.getSlot())
                        .setAsset(material.assetId()).setEquipSound(SoundEvents.ARMOR_EQUIP_LEATHER)
                        .setDamageOnHurt(true).build()));
        this.slot = type.getSlot();
    }

    private static boolean isPiece(ItemStack stack, EquipmentSlot slot) {
        return stack.getItem() instanceof Hazmat piece && piece.slot == slot;
    }

    /** Charged quantum pieces can substitute any slot, including the helmet, for exposure checks. */
    public static boolean complete(LivingEntity entity) {
        for (var slot : SLOTS) {
            ItemStack stack = entity.getItemBySlot(slot);
            if (isPiece(stack, slot)) continue;
            if (!(stack.getItem() instanceof Wearables item) || !item.gear.suit() || item.tier() != 4
                    || !item.gear.slot.name().equals(slot.name()) || EnergizedItem.charge(stack) <= 0) return false;
        }
        return true;
    }

    /** ItemArmorHazmat.getProperties grants full damage absorption only to the hazmat head piece. */
    public static boolean shieldsDamage(LivingEntity entity) {
        return isPiece(entity.getItemBySlot(HEAD), HEAD) && complete(entity);
    }

    @Override public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, EquipmentSlot worn) {
        if (slot != HEAD || worn != HEAD || !(owner instanceof ServerPlayer player)
                || !player.isAlive() || player.isSpectator()) return;
        if (player.isOnFire() && complete(player)) {
            if (player.isInLava())
                player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 20, 0, true, true));
            player.clearFire();
        }
        if (player.getAirSupply() <= 100 && !player.isCreative()) refill(player);
    }

    /** Drain at most one shell per slot, preserving the unconsumed gas and shell components. */
    private static void refill(ServerPlayer player) {
        var inventory = player.getInventory();
        int air = player.getAirSupply();
        int capacity = Math.min(300, player.getMaxAirSupply());
        int needed = (capacity - Math.max(air, -1000)) * 1000 / 150;
        int supplied = 0;
        var cells = NativeCells.resolve();
        var gas = FluidContent.fluid(FluidKind.AIR);
        var bucket = BuiltInRegistries.ITEM.getValue(EquipmentContent.id("air_bucket"));
        for (int i = 0; i < inventory.getNonEquipmentItems().size() && needed >= 7; i++) {
            var full = inventory.getItem(i);
            if (full.isEmpty()) continue;
            int amount;
            ItemStack returned;
            if (full.is(bucket)) {
                if (needed < 1000) continue;
                amount = 1000;
                returned = full.transmuteCopy(Items.BUCKET, 1);
            } else {
                var state = cells.read(full);
                if (state == null || state.fluid() != gas || state.amount() < 7 || !state.patch().isEmpty()) continue;
                amount = Math.min(needed, state.amount());
                returned = cells.write(full, gas, state.patch(), state.amount() - amount);
                if (returned.isEmpty()) continue;
            }
            if (full.getCount() == 1) inventory.setItem(i, returned);
            else {
                // Inventory.add silently discards remainders in creative mode.
                if (!inventory.add(returned)) continue;
                full.shrink(1);
            }
            supplied += amount;
            needed -= amount;
            inventory.setChanged();
        }
        if (supplied > 0) player.setAirSupply(air + supplied * 150 / 1000);
    }

    static boolean sealedSource(LivingEntity owner, DamageSource source) {
        boolean hot = source.is(DamageTypes.IN_FIRE) || source.is(DamageTypes.LAVA) || source.is(DamageTypes.HOT_FLOOR);
        if (!(hot || source.is(ELECTRICITY)) || !complete(owner)) return false;
        if (hot && isPiece(owner.getItemBySlot(HEAD), HEAD))
            owner.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 60, 1));
        return true;
    }

    /** Nano and quantum fall cancellation also works on other living entities with boots. */
    public static boolean cushion(LivingEntity owner, double distance, DamageSource source) {
        if (!(owner.level() instanceof ServerLevel) || owner.isSpectator()
                || owner instanceof ServerPlayer player && player.isCreative()
                || !source.is(DamageTypeTags.IS_FALL)) return false;
        var boots = owner.getItemBySlot(FEET);
        var piece = boots.getItem() instanceof Wearables item ? item.gear : null;
        int rubber = owner instanceof ServerPlayer && isPiece(boots, FEET)
                ? boots.getMaxDamage() - boots.getDamageValue() : 0;
        if (piece == null && rubber == 0) return false;
        var fall = SuitProtection.cushion(distance, piece, EnergizedItem.charge(boots), rubber);
        if (fall.wear() > 0) boots.hurtAndBreak(fall.wear(), owner, FEET);
        return fall.cancelled() && (fall.eu() == 0 || EnergizedItem.consume(boots, fall.eu()));
    }
}
