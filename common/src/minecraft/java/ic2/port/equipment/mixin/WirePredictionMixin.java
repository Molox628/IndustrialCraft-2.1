package ic2.port.equipment.mixin;

import ic2.port.energy.WireEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The shell is a property of a live conductor. Keep its client tile until the server
 * confirms the break, so its update cannot be lost while the client predicts air.
 * The caller still sends the ordinary START/STOP_DESTROY_BLOCK action to the server. */
@Mixin(MultiPlayerGameMode.class)
abstract class WirePredictionMixin {
    @Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;)Z", at = @At("HEAD"), cancellable = true)
    private void ic2$keepCoatedWire(BlockPos pos, CallbackInfoReturnable<Boolean> callback) {
        var world = Minecraft.getInstance().level;
        if (world != null && world.isLoaded(pos) && world.getBlockEntity(pos) instanceof WireEntity wire && wire.isFoamed())
            callback.setReturnValue(false);
    }
}
