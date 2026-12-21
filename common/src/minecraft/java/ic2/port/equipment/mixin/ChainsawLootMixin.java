package ic2.port.equipment.mixin;

import ic2.port.equipment.ChainsawShearing;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Preserve both loaders' permission, break-event and drop paths, including the final powered use. */
@Mixin(ServerPlayerGameMode.class)
abstract class ChainsawLootMixin {
    @ModifyArg(method = "destroyBlock", index = 5, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;playerDestroy(Lnet/minecraft/server/level/ServerLevel;"
                    + "Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/core/BlockPos;"
                    + "Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;"
                    + "Lnet/minecraft/world/item/ItemStack;)V"))
    private ItemStack ic2$shear(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state,
                               BlockEntity tile, ItemStack beforeMining) {
        return ChainsawShearing.lootTool(state, beforeMining);
    }
}
