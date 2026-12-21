package ic2.port.equipment;

import ic2.port.energy.ChargeBar;
import ic2.api.energy.ElectricDevice;
import ic2.port.energy.EnergizedItem;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;

abstract class ChargedGear extends Item implements ElectricDevice {
    final Gear gear;
    ChargedGear(Properties properties, Gear gear) {
        super(properties);
        this.gear = gear;
    }
    @Override public int tier() { return gear.tier(); }
    @Override public int capacity() { return gear.capacity(); }
    @Override public int transferLimit() { return gear.transferLimit(); }
    @Override public boolean canProvideEnergy() { return gear.canProvideEnergy(); }

    /** ElectricItemManager.use charges from compatible worn power packs before and after an action. */
    private static void topUp(ItemStack stack, LivingEntity owner) {
        if (!(stack.getItem() instanceof ElectricDevice gear) || stack.getCount() != 1) return;
        int room = gear.capacity() - EnergizedItem.charge(stack);
        if (room <= 0) return;
        var source = owner.getItemBySlot(EquipmentSlot.CHEST);
        if (stack != source && source.getItem() instanceof Wearables pack && pack.canProvideEnergy() && pack.tier() >= gear.tier())
            EnergizedItem.addCraftingCharge(stack, EnergizedItem.manualDischarge(source, Integer.MAX_VALUE, room));
    }

    static boolean useCharge(ItemStack stack, int amount, LivingEntity owner) {
        // GatewayElectricItemManager checks the available EU, but makes no transfer for creative users.
        if (owner instanceof Player player && player.isCreative()) return EnergizedItem.charge(stack) >= amount;
        topUp(stack, owner);
        if (amount == 0) return true;
        if (!EnergizedItem.consume(stack, amount)) return false;
        topUp(stack, owner);
        return true;
    }

    private static String legacyMode(Gear gear) {
        return switch (gear) {
            case NANO_HELMET, QUANTUM_HELMET -> "Nightvision";
            case NIGHTVISION_GOGGLES, NANO_SABER -> "active";
            case CHAINSAW -> "disableShear";
            default -> null;
        };
    }

    static int mode(ItemStack stack) {
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (stack.getItem() instanceof ChargedGear item) {
            var key = legacyMode(item.gear);
            if (key != null && data.contains(key)) return data.getBooleanOr(key, false) ? 1 : 0;
        }
        return data.getIntOr("ic2Mode", 0);
    }

    static void mode(ItemStack stack, int mode) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            // Keep worlds and add-ons that use the pre-26.4.11 numerical mode readable.
            tag.putInt("ic2Mode", mode);
            if (stack.getItem() instanceof ChargedGear item) {
                String key = legacyMode(item.gear);
                if (key != null) tag.putBoolean(key, mode == 1);
                if (item.gear == Gear.MINING_LASER) tag.putInt("laserSetting", mode);
            }
        });
    }

    @Override public boolean isBarVisible(ItemStack stack) { return EnergizedItem.charge(stack) < capacity(); }
    @Override public int getBarWidth(ItemStack stack) { return ChargeBar.width(EnergizedItem.charge(stack),capacity()); }
    @Override public int getBarColor(ItemStack stack) { return ChargeBar.color(EnergizedItem.charge(stack),capacity()); }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                          Consumer<Component> tooltip, TooltipFlag flag) {
        if (gear == Gear.MINING_LASER)
            tooltip.accept(Component.translatable("ic2.hud.mode", MiningLaser.setting(stack)));
        if (gear.scannerRadius() > 0) tooltip.accept(Component.translatable("ic2.scanner.range", gear.scannerRadius()));
        tooltip.accept(Component.literal(HudReadout.charge(EnergizedItem.charge(stack), capacity())));
        if (gear == Gear.CHAINSAW && (flag.isAdvanced() || mode(stack) == 1))
            tooltip.accept(Component.translatable(mode(stack) == 1 ? "ic2.hud.shear.off" : "ic2.hud.shear.on"));
    }
}
