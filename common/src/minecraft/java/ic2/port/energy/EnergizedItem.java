package ic2.port.energy;

import ic2.api.energy.ElectricDevice;
import ic2.port.equipment.JetpackAttachment;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/** Stack-local charge, shared by storage blocks, power tools and rechargeable batteries. */
public final class EnergizedItem extends Item implements ElectricDevice {
    private static final String CHARGE = "ic2Charge";
    private final Battery battery;
    EnergizedItem(Properties properties, Battery battery) {
        super(properties.stacksTo(1));
        this.battery = battery;
    }
    @Override public int tier() { return battery.tier(); }
    @Override public int capacity() { return battery.capacity(); }
    @Override public int transferLimit() { return battery.transferLimit(); }
    @Override public boolean canProvideEnergy() { return true; }
    int stage(ItemStack stack) { return battery.stage(charge(stack)); }

    static final class Disposable extends Item implements ElectricDevice {
        Disposable(Properties properties) { super(properties); }
        @Override public int tier() { return 1; }
        @Override public int capacity() { return 1200; }
        @Override public int transferLimit() { return capacity(); }
        @Override public boolean canProvideEnergy() { return true; }
        @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
            ItemStack source = player.getItemInHand(hand);
            int left = capacity();
            for (int i = 0; i < 9 && left > 0; i++) {
                var target = player.getInventory().getItem(i);
                if (!accepts(target, tier(), false)) continue;
                int stored = charge(target);
                int moved = Math.min(left, device(target).capacity() - stored);
                if (moved > 0 && !level.isClientSide()) store(target, stored + moved);
                left -= moved;
            }
            if (left == capacity()) return InteractionResult.PASS;
            if (!level.isClientSide()) {
                source.shrink(1);
                player.getInventory().setChanged();
            }
            return InteractionResult.SUCCESS;
        }
    }

    public static boolean isBattery(ItemStack stack, int tier) {
        if (stack.getItem() instanceof Disposable) return tier >= 1 && !stack.isEmpty();
        return stack.getCount() == 1 && stack.getItem() instanceof ElectricDevice d && d.tier() <= tier;
    }
    /** A chest item with an attached pack uses its own cell if it already has one. */
    public static ElectricDevice device(ItemStack stack) {
        if (stack.getItem() instanceof ElectricDevice cell) return cell;
        return JetpackAttachment.cell(stack);
    }

    private static final Identifier ENERGIUM = Identifier.fromNamespaceAndPath("ic2","energium_dust");

    private static int oneUse(ItemStack stack, int tier) {
        if (stack.isEmpty()) return 0;
        if (stack.getItem() instanceof Disposable cell) return tier >= cell.tier() ? cell.capacity() : 0;
        if (stack.is(Items.REDSTONE)) return 800;
        return ENERGIUM.equals(BuiltInRegistries.ITEM.getKey(stack.getItem())) ? 16_000 : 0;
    }

    private static boolean compatible(ItemStack stack, int tier, boolean discharge) {
        if (stack.getCount() != 1 || stack.getItem() instanceof Disposable) return false;
        ElectricDevice cell = device(stack);
        return cell != null && cell.tier() <= tier && (!discharge || cell.canProvideEnergy());
    }

    /** Match the original slots' simulated charge/discharge, including the starting state of the item. */
    public static boolean accepts(ItemStack stack, int tier, boolean discharge) {
        if (discharge && oneUse(stack,tier) > 0) return true;
        if (!compatible(stack,tier,discharge)) return false;
        return discharge ? charge(stack) > 0 : charge(stack) < device(stack).capacity();
    }

    public static boolean complete(ItemStack stack, int tier, boolean discharge) {
        return compatible(stack,tier,discharge) && charge(stack) ==
                (discharge ? 0 : device(stack).capacity());
    }

    public static int charge(ItemStack stack) {
        if (stack.getItem() instanceof Disposable battery && !stack.isEmpty()) return battery.capacity();
        ElectricDevice d = device(stack);
        if (stack.getCount() != 1 || d == null) return 0;
        int stored = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getIntOr(CHARGE, 0);
        return Math.clamp(stored, 0, d.capacity());
    }
    private static void store(ItemStack stack, int amount) {
        if (stack.getItem() instanceof EnergizedItem item) {
            var model = stack.getOrDefault(DataComponents.CUSTOM_MODEL_DATA, CustomModelData.EMPTY);
            int stage = item.battery.stage(amount);
            if (!Float.valueOf(stage).equals(model.getFloat(0)))
                stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of((float)stage),
                        model.flags(), model.strings(), model.colors()));
        }
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            if (amount == 0) tag.remove(CHARGE);
            else tag.putInt(CHARGE, amount);
        });
        ic2.port.equipment.ToolAttack.chargeChanged(stack);
    }
    /** AdvRecipe carries input EU across crafting without the per-tick transfer limit. */
    public static int addCraftingCharge(ItemStack result, long extraEu) {
        ElectricDevice cell = device(result);
        if (extraEu <= 0 || cell == null || result.getItem() instanceof Disposable || result.getCount() != 1) return 0;
        int old = charge(result);
        int accepted = (int)Math.min(extraEu, cell.capacity() - old);
        if (accepted > 0) store(result, old + accepted);
        return accepted;
    }

    /** Consume a tool action or leave the stack unchanged when the charge is insufficient. */
    public static boolean consume(ItemStack stack, int amount) {
        int current = charge(stack);
        if (amount <= 0 || current < amount) return false;
        store(stack, current - amount);
        return true;
    }
    /** External electric-item discharge, without a per-tick limit or a disposable fuel fallback. */
    public static int manualDischarge(ItemStack stack, int tier, int limit) {
        if (limit <= 0 || !compatible(stack,tier,true)) return 0;
        int sent = Math.min(charge(stack),limit);
        return consume(stack,sent) ? sent : 0;
    }

    public static int transfer(ItemStack stack, int tier, int amount, boolean discharge) {
        if (amount <= 0 || stack.isEmpty()) return 0;
        int disposable = discharge ? oneUse(stack,tier) : 0;
        if (disposable > 0) {
            stack.shrink(1);
            return Math.min(amount,disposable);
        }
        if (!compatible(stack,tier,discharge)) return 0;
        int stored = charge(stack);
        int moved = Battery.transfer(device(stack), tier, stored, amount, discharge);
        if (moved > 0) store(stack, stored + (discharge ? -moved : moved));
        return moved;
    }

    private static int mode(ItemStack stack) {
        int mode = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getIntOr("ic2Mode", 0);
        return mode >= 0 && mode < 3 ? mode : 0;
    }

    @Override public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, EquipmentSlot slot) {
        if (!(owner instanceof ServerPlayer player) || !battery.automatic()) return;
        int mode = mode(stack);
        if (!battery.active(level.getGameTime(), mode)) return;
        int budget = Math.min(transferLimit(), charge(stack));
        int remaining = budget;
        for (int i = 0; i < 9 && remaining > 0; i++) {
            ItemStack target = player.getInventory().getItem(i);
            if (mode == 2 && target == player.getMainHandItem()) continue;
            if (target.getItem() instanceof EnergizedItem item && item.battery.automatic()) continue;
            remaining -= transfer(target, tier(), remaining, false);
        }
        if (remaining < budget) {
            consume(stack, budget - remaining);
            player.getInventory().setChanged();
        }
    }

    @Override public boolean isBarVisible(ItemStack stack) { return EnergizedItem.charge(stack) < capacity(); }
    @Override public int getBarWidth(ItemStack stack) { return ChargeBar.width(EnergizedItem.charge(stack),capacity()); }
    @Override public int getBarColor(ItemStack stack) { return ChargeBar.color(EnergizedItem.charge(stack),capacity()); }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                         Consumer<Component> tooltip, TooltipFlag flag) {
        if (battery.automatic()) tooltip.accept(Component.translatable("ic2.charger." + mode(stack)));
    }
    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack source = player.getItemInHand(hand);
        if (battery.automatic()) {
            if (!level.isClientSide()) {
                int next = (mode(source) + 1) % 3;
                CustomData.update(DataComponents.CUSTOM_DATA, source, tag -> tag.putInt("ic2Mode", next));
                player.sendOverlayMessage(Component.translatable("ic2.charger." + next));
            }
            return InteractionResult.SUCCESS;
        }
        if (!level.isClientSide()) {
            int remaining = charge(source);
            for (int i = 0; i < 9 && remaining > 0; i++) {
                ItemStack target = player.getInventory().getItem(i);
                if (source == target || !accepts(target, tier(), false)) continue;
                ElectricDevice device = device(target);
                int old = charge(target);
                if (device.canProvideEnergy() && old > 0) continue;
                int amount = Math.min(Math.min(remaining, 2 * transferLimit()), device.capacity() - old);
                if (amount > 0) {
                    store(target, old + amount);
                    remaining -= amount;
                }
            }
            if (remaining != charge(source)) {
                store(source, remaining);
                player.getInventory().setChanged();
            }
        }
        return InteractionResult.SUCCESS;
    }
}
