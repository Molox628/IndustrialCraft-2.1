package ic2.port.equipment.mixin;

import ic2.port.equipment.NoVanillaRepair;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GrindstoneMenu.class)
abstract class GrindstoneRepairMixin {
    @Inject(method="computeResult", at=@At("HEAD"), cancellable=true)
    private void ic2$preventRepair(ItemStack first, ItemStack second, CallbackInfoReturnable<ItemStack> result) {
        if (NoVanillaRepair.blocked(first, second)) result.setReturnValue(ItemStack.EMPTY);
    }
}
