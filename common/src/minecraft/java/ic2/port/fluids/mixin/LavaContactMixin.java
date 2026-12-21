package ic2.port.fluids.mixin;

import ic2.port.fluids.FluidContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LiquidBlock.class)
abstract class LavaContactMixin {
    // NeoForge routes both entry points through FluidInteractionRegistry. Fabric calls the
    // vanilla method. Test the result after either path to preserve water and basalt rules.
    @Inject(method = "onPlace", at = @At("TAIL"))
    private void ic2$placedLava(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved,
                                CallbackInfo ci) {
        ic2$mixWithCoolant(level, pos, state);
    }

    @Inject(method = "neighborChanged", at = @At("TAIL"))
    private void ic2$neighborLava(BlockState state, Level level, BlockPos pos, Block changed,
                                  Orientation orientation, boolean moving, CallbackInfo ci) {
        ic2$mixWithCoolant(level, pos, state);
    }

    @Unique
    private static void ic2$mixWithCoolant(Level level, BlockPos pos, BlockState state) {
        if (!state.is(Blocks.LAVA) || level.isClientSide() || level.getBlockState(pos) != state) return;
        int depth = state.getValue(LiquidBlock.LEVEL);
        if (depth > 4) return;
        for (var side : Direction.values()) {
            if (side == Direction.DOWN) continue;
            var next = pos.relative(side);
            if (!level.isLoaded(next) || !FluidContent.waterMaterial(level.getFluidState(next).getType())) continue;
            level.setBlockAndUpdate(pos, (depth == 0 ? Blocks.OBSIDIAN : Blocks.COBBLESTONE).defaultBlockState());
            level.levelEvent(LevelEvent.LAVA_FIZZ, pos, 0);
            return;
        }
    }
}
