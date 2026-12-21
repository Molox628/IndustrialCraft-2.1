package ic2.port.fluids;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.redstone.Orientation;

final class IndustrialLiquid extends LiquidBlock {
    final FluidKind kind;

    IndustrialLiquid(IndustrialFluid fluid, Properties properties) {
        super(fluid, properties);
        kind = fluid.kind;
    }

    @Override public ItemStack pickupBlock(LivingEntity user, LevelAccessor level, BlockPos pos, BlockState state) {
        // IC2BucketHandler cancels the player's FillBucketEvent. Dispensers can still pump a source.
        return user instanceof Player ? ItemStack.EMPTY : super.pickupBlock(user, level, pos, state);
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity user, ItemStack stack) {
        super.setPlacedBy(level, pos, state, user, stack);
        if (!level.isClientSide() && kind.dispersesOnBlockPlacement()) {
            level.setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            level.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1,
                    .8f + level.getRandom().nextFloat() * .4f);
        }
    }

    @Override public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        ((IndustrialFluid) fluid).contact(level, entity);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState replaced, boolean moved) {
        super.onPlace(state, level, pos, replaced, moved);
        harden(level, pos, state);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor,
                                             Orientation orientation, boolean moved) {
        super.neighborChanged(state, level, pos, neighbor, orientation, moved);
        harden(level, pos, state);
    }

    boolean harden(Level level, BlockPos pos, BlockState state) {
        if (level.isClientSide() || kind != FluidKind.PAHOEHOE_LAVA) return false;
        for (var side : Direction.values()) {
            var adjacent = pos.relative(side);
            if (!level.isLoaded(adjacent)) continue;
            var other = level.getFluidState(adjacent).getType();
            if (other == Fluids.WATER || other instanceof IndustrialFluid liquid && kind.hardensAgainst(liquid.kind.temperature)) {
                if (state.getValue(LEVEL) == 0) level.setBlockAndUpdate(pos, FluidContent.basalt.get().defaultBlockState());
                else level.setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                return true;
            }
        }
        return false;
    }
}
