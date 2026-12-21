package ic2.port.energy;

import ic2.api.energy.Side;
import ic2.port.config.ExperimentalConfig;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;

/** Shared slot contract for the menu, automation and server ticks. */
public final class StorageSlots {
    private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.FEET, EquipmentSlot.LEGS,
            EquipmentSlot.CHEST, EquipmentSlot.HEAD);

    public static boolean accepts(int slot, ItemStack stack, int tier) {
        return (slot == 0 || slot == 1) && EnergizedItem.accepts(stack, tier, slot == 1);
    }

    public static boolean canInsert(int slot, ItemStack stack, int tier, Direction face) {
        int preferred = face == null ? -1 : StorageLayout.preferredSocket(Side.valueOf(face.name()));
        return accepts(slot, stack, tier)
                && StorageLayout.socketReachable(slot, preferred, accepts(1 - slot, stack, tier));
    }

    public static boolean canExtract(Container tile, int slot, Direction face) {
        if (slot != 0 && slot != 1) return false;
        int preferred = face == null ? -1 : StorageLayout.preferredSocket(Side.valueOf(face.name()));
        return StorageLayout.socketReachable(slot, preferred, !tile.getItem(1 - slot).isEmpty());
    }

    public static int discharge(ItemStack stack, int tier, int room) {
        return EnergizedItem.transfer(stack,tier,room,true);
    }

    /** The pad bypasses per-item transfer limits. Each stack gets at most two ticks of output. */
    public static int chargePlayer(Player player, int tier, int stored) {
        int remaining = stored;
        for (var slot : ARMOR) remaining -= chargeWorn(player.getItemBySlot(slot), tier, remaining);
        for (var stack : player.getInventory().getNonEquipmentItems()) {
            if (remaining == 0) break;
            remaining -= chargeWorn(stack, tier, remaining);
        }
        if (remaining < stored) player.getInventory().setChanged();
        return stored - remaining;
    }

    private static int chargeWorn(ItemStack stack, int tier, int remaining) {
        if (remaining <= 0 || stack.isEmpty() || !EnergizedItem.accepts(stack, tier, false)) return 0;
        return EnergizedItem.addCraftingCharge(stack, StorageLayout.padOffer(tier, remaining));
    }

    public static void retain(List<ItemStack> drops, Block block, int eu) {
        double ratio = Math.clamp(ExperimentalConfig.number("balance/energyRetainedInStorageBlockDrops", .8), 0, 1);
        int retained = (int)(eu * ratio);
        if (retained > 0) for (var stack : drops) {
            if (stack.getItem() == block.asItem() && stack.getCount() == 1) {
                CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt("ic2StoredEu", retained));
                break;
            }
        }
    }

    public static int retained(ItemStack stack, int capacity) {
        int stored = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getIntOr("ic2StoredEu", 0);
        return stored > 0 && stored <= capacity ? stored : 0;
    }

    private StorageSlots() {}
}
