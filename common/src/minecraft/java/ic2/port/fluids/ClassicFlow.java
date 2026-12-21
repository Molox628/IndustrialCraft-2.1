package ic2.port.fluids;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

import static net.minecraft.world.level.block.LiquidBlock.LEVEL;

/**
 * Eight quanta, vertical flow first and a four-block slope search, as in Forge's
 * BlockFluidClassic. In 26.4 the source and partial levels share a native fluid.
 */
final class ClassicFlow {
    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
    private static final int NO_OUTLET = 1000;
    private final IndustrialFluid fluid;
    private final Direction vertical;

    ClassicFlow(IndustrialFluid fluid) {
        this.fluid = fluid;
        vertical = fluid.kind.rises() ? Direction.UP : Direction.DOWN;
    }

    private boolean same(BlockGetter level, BlockPos pos) {
        return loaded(level, pos) && level.getFluidState(pos).is(fluid);
    }

    static boolean displaces(Fluid incoming, Fluid other) {
        if (incoming == other) return false;
        return density(incoming) > density(other);
    }

    private static int density(Fluid fluid) {
        if (fluid == Fluids.WATER) return 1000;
        if (fluid == Fluids.LAVA) return 3000;
        return fluid instanceof IndustrialFluid liquid ? liquid.kind.density : Integer.MAX_VALUE;
    }

    private boolean canEnter(ServerLevel level, BlockPos pos) {
        if (!level.isInWorldBounds(pos) || !level.isLoaded(pos)) return false;
        var target = level.getBlockState(pos);
        if (target.isAir()) return true;
        if (target.hasBlockEntity()) return false;
        if (target.getBlock() instanceof LiquidBlock)
            return displaces(fluid, target.getFluidState().getType());
        if (target.is(Blocks.COBWEB)) return true;
        if (target.is(Blocks.LADDER) || target.is(Blocks.SUGAR_CANE) || target.is(Blocks.NETHER_PORTAL)) return false;
        // Protect waterlogged blocks, doors and non-replaceable machine parts.
        return target.getFluidState().isEmpty() && target.canBeReplaced(fluid);
    }

    private boolean opening(ServerLevel level, BlockPos pos) {
        return same(level, pos) || canEnter(level, pos);
    }

    private int outletCost(ServerLevel level, BlockPos pos, Direction from, int depth) {
        if (!opening(level, pos) || level.getFluidState(pos).isSourceOfType(fluid)) return NO_OUTLET;
        if (opening(level, pos.relative(vertical))) return depth;
        if (depth >= 4) return NO_OUTLET;
        int cost = NO_OUTLET;
        for (var side : HORIZONTAL) {
            if (side != from.getOpposite()) cost = Math.min(cost, outletCost(level, pos.relative(side), side, depth + 1));
            if (cost == depth + 1) break;
        }
        return cost;
    }

    private void enter(ServerLevel level, BlockPos dest, BlockState state, int depth) {
        var previous = level.getBlockState(dest);
        if (level.setBlockAndUpdate(dest, state.setValue(LEVEL, depth)) &&
                !previous.isAir() && previous.getFluidState().isEmpty() && !previous.is(Blocks.SNOW))
            Block.dropResources(previous, level, dest);
    }

    private boolean loaded(BlockGetter level, BlockPos pos) {
        return !(level instanceof ServerLevel server) || server.isLoaded(pos);
    }

    private boolean wall(BlockGetter level, BlockPos pos, Direction side) {
        if (!loaded(level, pos)) return false;
        var state = level.getBlockState(pos);
        return !state.getFluidState().is(fluid) && !state.is(Blocks.ICE)
                && !(state.getBlock() instanceof StairBlock) && state.isFaceSturdy(level, pos, side);
    }

    /** Vertical feed restores the full eight quanta for flow and texture orientation. */
    Vec3 vector(BlockGetter level, BlockPos pos) {
        int current = remaining(level, pos);
        int x = 0, z = 0;
        var feed = pos.relative(vertical.getOpposite());
        boolean column = same(level, feed), againstWall = false;
        for (var side : HORIZONTAL) {
            var next = pos.relative(side);
            if (!loaded(level, next)) continue;
            if (column && (wall(level, next, side) || wall(level, feed.relative(side), side))) againstWall = true;
            int neighbor = remaining(level, next);
            int difference = current - neighbor;
            if (neighbor == 0) {
                if (level.getBlockState(next).isSolid()) continue;
                int drop = remaining(level, next.relative(vertical));
                if (drop == 0) continue;
                difference = current + 8 - drop;
            }
            x += side.getStepX() * difference;
            z += side.getStepZ() * difference;
        }
        var result = new Vec3(x, 0, z).normalize();
        return againstWall ? result.add(0, 6 * vertical.getStepY(), 0).normalize() : result;
    }

    private int remaining(BlockGetter level, BlockPos pos) {
        if (!same(level, pos)) return 0;
        if (same(level, pos.relative(vertical.getOpposite()))) return 8;
        return 8 - level.getBlockState(pos).getValue(LEVEL);
    }

    void tick(ServerLevel level, BlockPos pos, BlockState state) {
        int depth = state.getValue(LEVEL);
        boolean fromAboveOrBelow = same(level, pos.relative(vertical.getOpposite()));
        if (depth != 0) {
            int supply = fromAboveOrBelow ? 8 : 0;
            if (supply == 0) for (var side : HORIZONTAL)
                supply = Math.max(supply, remaining(level, pos.relative(side)));
            if (supply <= 1) {
                level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                // The last decaying layer can still descend one block on this step.
                var next = pos.relative(vertical);
                if (canEnter(level, next)) enter(level, next, state, 1);
                return;
            }
            if (depth != 9 - supply) {
                depth = 9 - supply;
                state = state.setValue(LEVEL, depth);
                level.setBlockAndUpdate(pos, state);
                level.scheduleTick(pos, fluid, fluid.kind.tickDelay());
            }
        }
        var next = pos.relative(vertical);
        if (canEnter(level, next)) {
            enter(level, next, state, 1);
            return;
        }
        if (depth >= 7 || depth != 0 && same(level, next)) return;
        int best = NO_OUTLET;
        int[] costs = new int[4];
        for (int i = 0; i < HORIZONTAL.length; i++) {
            var side = HORIZONTAL[i];
            costs[i] = outletCost(level, pos.relative(side), side, 0);
            best = Math.min(best, costs[i]);
        }
        for (int i = 0; i < HORIZONTAL.length; i++) {
            if (costs[i] != best) continue;
            var dest = pos.relative(HORIZONTAL[i]);
            if (canEnter(level, dest)) enter(level, dest, state, fromAboveOrBelow ? 1 : depth + 1);
        }
    }
}
