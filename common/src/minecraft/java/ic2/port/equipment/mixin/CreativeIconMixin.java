package ic2.port.equipment.mixin;

import ic2.port.IndustrialTab;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** getIconItem normally caches forever. Only IC2 changes icons and only at Halloween. */
@Mixin(CreativeModeTab.class)
abstract class CreativeIconMixin {
    @Unique private int ic2$frame;
    @Inject(method="getIconItem",at=@At("HEAD"),cancellable=true)
    private void ic2$seasonalIcon(CallbackInfoReturnable<ItemStack> result) {
        if (IndustrialTab.SEASONAL && IndustrialTab.ID.equals(BuiltInRegistries.CREATIVE_MODE_TAB.getKey(
                (CreativeModeTab)(Object)this))) {
            ic2$frame=(ic2$frame+1)%5000;
            result.setReturnValue(IndustrialTab.seasonalIcon(ic2$frame));
        }
    }
}
