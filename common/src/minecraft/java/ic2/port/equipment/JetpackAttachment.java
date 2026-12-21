package ic2.port.equipment;

import ic2.api.energy.ElectricDevice;
import ic2.port.config.ExperimentalConfig;
import ic2.port.energy.EnergizedItem;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.phys.Vec3;

/** Electric jetpacks on non-IC2 armour participate in charging without replacing the chest item. */
public final class JetpackAttachment {
    private static final String ATTACHED = "hasIC2Jetpack";
    private static final String HOVER = "hoverMode";

    private static boolean chest(ItemStack stack) {
        var equippable = stack.get(DataComponents.EQUIPPABLE);
        return equippable != null && equippable.slot() == EquipmentSlot.CHEST;
    }

    public static ElectricDevice cell(ItemStack stack) {
        if (stack.isEmpty() || !chest(stack)) return null;
        var data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getBooleanOr(ATTACHED, false) ? Gear.JETPACK_ELECTRIC : null;
    }

    private static boolean allowed(ItemStack stack) {
        if (!chest(stack) || cell(stack) != null) return false;
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        if (id.equals("ic2:jetpack") || id.equals("ic2:jetpack_electric") || id.equals("ic2:quantum_chestplate")) return false;
        for (String blocked : ExperimentalConfig.text("recipes/jetpackAttachmentBlacklist", "").split(","))
            if (id.equals(blocked.trim())) return false;
        return true;
    }

    static ItemStack assemble(CraftingInput grid) {
        if (grid.ingredientCount() != 3) return ItemStack.EMPTY;
        ItemStack armor = ItemStack.EMPTY, pack = ItemStack.EMPTY;
        boolean plate = false;
        for (ItemStack stack : grid.items()) {
            if (stack.isEmpty()) continue;
            if (stack.getItem() instanceof Wearables item && item.gear == Gear.JETPACK_ELECTRIC) pack = stack;
            else if (EquipmentContent.id(EquipmentContent.PLATE).equals(BuiltInRegistries.ITEM.getKey(stack.getItem())))
                plate = true;
            else if (allowed(stack)) armor = stack;
            else return ItemStack.EMPTY;
        }
        if (armor.isEmpty() || pack.isEmpty() || !plate) return ItemStack.EMPTY;
        var result = armor.copyWithCount(1);
        CustomData.update(DataComponents.CUSTOM_DATA, result, tag -> tag.putBoolean(ATTACHED, true));
        EnergizedItem.addCraftingCharge(result, EnergizedItem.charge(pack));
        return result;
    }

    public static void recover(ServerPlayer player, ItemStack broken) {
        // The break callback carries a copy from before shrink. Only replace a consumed
        // chest item. A replacement from another mod or a repeated notification wins.
        if (!broken.isBroken() || broken.getCount()!=1 || cell(broken) == null
                || !player.getItemBySlot(EquipmentSlot.CHEST).isEmpty()) return;
        var pack = new ItemStack(BuiltInRegistries.ITEM.getValue(EquipmentContent.id(Gear.JETPACK_ELECTRIC.id())));
        EnergizedItem.addCraftingCharge(pack, EnergizedItem.charge(broken));
        player.setItemSlot(EquipmentSlot.CHEST, pack);
    }

    public static void tick(ServerPlayer player) {
        var stack = player.getItemBySlot(EquipmentSlot.CHEST);
        var gear = stack.getItem() instanceof Wearables item ? item.gear : null;
        boolean quantum = gear == Gear.QUANTUM_CHESTPLATE;
        if (!quantum && gear != Gear.JETPACK_ELECTRIC && cell(stack) == null) return;
        var kind = quantum ? JetpackFlight.Pack.QUANTUM : JetpackFlight.Pack.ELECTRIC;
        int cost = fly(player, stack, kind, EnergizedItem.charge(stack), quantum ? gear.capacity() : Gear.JETPACK_ELECTRIC.capacity());
        if (cost > 0) EnergizedItem.consume(stack, cost);
    }

    /** Called only from the fuel pack's equipped inventory tick. */
    public static int fuelTick(ServerPlayer player, ItemStack stack, int fuel, int capacity) {
        return fly(player, stack, JetpackFlight.Pack.BIOGAS, fuel, capacity);
    }

    private static int fly(ServerPlayer player, ItemStack stack, JetpackFlight.Pack kind, int charge, int capacity) {
        if (player.isPassenger() || player.isSpectator() || !player.isAlive() || player.getAbilities().flying
                || player.getItemBySlot(EquipmentSlot.CHEST) != stack || stack.getCount() != 1) return 0;
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        boolean hover = data.getBooleanOr(HOVER, false);
        boolean toggle = Controls.toggle(stack, Controls.state(player).flight());
        // Grounding clears stored hover after this movement step, as in JetpackLogic.
        boolean stepHover = toggle != hover;
        boolean nextHover = !player.onGround() && stepHover;
        if (nextHover != hover) {
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
                if (nextHover) tag.putBoolean(HOVER, true); else tag.remove(HOVER);
            });
            player.sendOverlayMessage(Component.translatable("ic2.hover." + (nextHover ? 1 : 0)));
        }
        var step = JetpackFlight.step(kind, charge, capacity, player.onGround(), stepHover, Controls.jump(player),
                player.isShiftKeyDown(), player.getDeltaMovement().y, player.getY(), player.level().getMaxY() + 1);
        if (step == null) return 0;
        if (Controls.forward(player)) player.moveRelative(.02F, new Vec3(0, 0, step.forward()));
        var movement = player.getDeltaMovement();
        player.setDeltaMovement(movement.x, step.velocityY(), movement.z);
        syncThrust(player);
        return step.cost();
    }

    static void syncThrust(ServerPlayer player) {
        // ServerEntity sends syncVelocity to the rider as well as the tracking clients.
        player.syncVelocity = true;
        player.resetFallDistance();
        if (player.connection != null) player.connection.resetFlyingTicks();
    }

    private JetpackAttachment() {}
}
