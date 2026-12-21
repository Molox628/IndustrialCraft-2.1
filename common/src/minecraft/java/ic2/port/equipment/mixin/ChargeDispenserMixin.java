package ic2.port.equipment.mixin;

import ic2.port.devices.ChargeDispenser;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.dispenser.DispenseBehavior;
import net.minecraft.core.dispenser.DispenseBehaviorIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DispenserBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(DispenserBlock.class)
abstract class ChargeDispenserMixin {
    @Inject(method="getDispenseMethods",at=@At("RETURN"),cancellable=true)
    private void ic2$itnt(ServerLevel level,ItemStack stack,CallbackInfoReturnable<List<DispenseBehavior>> result) {
        if(!BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(Identifier.fromNamespaceAndPath("ic2","itnt"))
                || !stack.isItemEnabled(level.enabledFeatures())) return;
        var type=stack.get(DataComponents.DISPENSE_BEHAVIOR);
        if(type!=null && type.is(DispenseBehaviorIds.DEFAULT)) result.setReturnValue(List.of(ChargeDispenser.INSTANCE));
    }
}
