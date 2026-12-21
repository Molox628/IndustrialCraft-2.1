package ic2.port.equipment.mixin;

import ic2.port.equipment.NoVanillaRepair;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RepairItemRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** ItemToolCrafting disabled two-item repairs. Vanilla now checks only the damage components. */
@Mixin(RepairItemRecipe.class)
abstract class CraftingToolRepairMixin {
    @Inject(method="canCombine", at=@At("HEAD"), cancellable=true)
    private static void ic2$excludeCraftingTools(ItemStack first,ItemStack second,CallbackInfoReturnable<Boolean> result) {
        if (NoVanillaRepair.blocked(first, second)) result.setReturnValue(false);
    }
}
