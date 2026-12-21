package ic2.port.fluids.mixin;

import ic2.port.fluids.CellDispense;
import ic2.port.fluids.WorldCells;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.dispenser.DispenseBehavior;
import net.minecraft.core.dispenser.DispenseBehaviorIds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DispenserBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(DispenserBlock.class)
abstract class CellDispenserMixin {
    @Inject(method = "getDispenseMethods", at = @At("RETURN"), cancellable = true)
    private void ic2$dispenseCell(ServerLevel level, ItemStack stack, CallbackInfoReturnable<List<DispenseBehavior>> result) {
        if (!WorldCells.isCell(stack) || !stack.isItemEnabled(level.enabledFeatures())) return;
        var type = stack.get(DataComponents.DISPENSE_BEHAVIOR);
        if (type == null || !type.is(DispenseBehaviorIds.DEFAULT)) return;
        // The default chain also includes equip_sulfur_cube in 26.4. Preserve every fallback.
        var actions = new ArrayList<>(result.getReturnValue());
        actions.addFirst(CellDispense.INSTANCE);
        result.setReturnValue(actions);
    }
}
