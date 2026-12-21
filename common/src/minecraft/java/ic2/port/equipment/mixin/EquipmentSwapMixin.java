package ic2.port.equipment.mixin;

import ic2.api.energy.ElectricDevice;
import ic2.port.energy.EnergizedItem;
import ic2.port.equipment.Wearables;
import net.minecraft.client.player.FirstPersonHandsAndItems;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** ItemIC2.shouldReequip and ItemToolIC2 ignored charge changes on otherwise identical tools.
 * Reproduce the electric update on a copy to account for the battery model stage as well. */
@Mixin(FirstPersonHandsAndItems.class)
abstract class EquipmentSwapMixin {
    @Inject(method = "shouldInstantlyReplaceVisibleItem", at = @At("RETURN"), cancellable = true)
    private void ic2$retainChargedTool(ItemStack visible, ItemStack held, LocalPlayer player,
                                       CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ() || visible.getCount() != 1 || held.getCount() != 1
                || visible.getItem() != held.getItem() || !(held.getItem() instanceof ElectricDevice)
                || held.getItem() instanceof Wearables
                || !BuiltInRegistries.ITEM.getKey(held.getItem()).getNamespace().equals("ic2")) return;

        int delta = EnergizedItem.charge(held) - EnergizedItem.charge(visible);
        if (delta == 0) return;
        ItemStack updated = visible.copy();
        if (delta < 0) EnergizedItem.consume(updated, -delta);
        else EnergizedItem.addCraftingCharge(updated, delta);
        if (ItemStack.matchesIgnoringComponents(updated, held, DataComponentType::ignoreSwapAnimation))
            result.setReturnValue(true);
    }
}
