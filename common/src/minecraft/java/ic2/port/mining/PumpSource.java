package ic2.port.mining;

import ic2.api.transport.FluidPort;
import ic2.port.fluids.ExternalIntake;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;

import static ic2.port.mining.MiningEntity.loaded;

/** Revalidated at each operation. Never hold a loaded chunk or tank reference across ticks. */
record PumpSource(BlockPos pos, String fluid, int amount, FluidPort port, Direction externalSide) {
    /** A pump follows the first adjacent miner in direction order, including the one below it. */
    static MiningEntity linkedMiner(ServerLevel level, BlockPos pos) {
        for (Direction direction : Direction.values()) {
            if (direction == Direction.UP) continue;
            BlockPos near = pos.relative(direction);
            if (loaded(level, near) && level.getBlockEntity(near) instanceof MiningEntity miner
                    && miner.kind == Mining.Machine.MINER) return miner;
        }
        return null;
    }

    static PumpSource find(ServerLevel level, BlockPos pos, Direction face, PumpTank tank) {
        var miner = linkedMiner(level, pos);
        boolean attached = miner != null;
        // While linked to a miner, do not bypass it and draw from a different source.
        BlockPos start = attached ? miner.liquid : pos.relative(face);
        if (start == null || !loaded(level, start)) return null;
        if (level.getBlockEntity(start) instanceof FluidPort port) {
            if (attached || !start.equals(pos.relative(face)) || !ic2.port.transport.TransportContent.canDrain(port, face.getOpposite())) return null;
            String fluid = port.fluidId();
            int room = Math.min(1000, tank.room(fluid));
            if (room == 0) return null;
            long amount = port.drain(fluid, room, true);
            return amount > 0 && amount <= room ? new PumpSource(start, fluid, (int)amount, port, null) : null;
        }
        if (!(level.getBlockState(start).getBlock() instanceof LiquidBlock)) {
            if (attached || level.isEmptyBlock(start)) return null;
            int room = Math.min(1000, PumpTank.CAPACITY - tank.amount());
            var draw = ExternalIntake.draw(level, start, face.getOpposite(), tank.fluid(), room, true);
            return draw == null ? null : new PumpSource(start, draw.fluid(), draw.amount(), null, face.getOpposite());
        }
        var fluid = level.getFluidState(start).getType();
        String id = BuiltInRegistries.FLUID.getKey(fluid).toString();
        if (tank.room(id) < 1000) return null;
        if (attached) {
            // A miner supplies one exact source. Do not redirect this intake to the top of the pool.
            return level.getFluidState(start).isSource() ? new PumpSource(start, id, 1000, null, null) : null;
        }
        int rise = ic2.port.fluids.FluidContent.rises(fluid) ? -1 : 1;
        BlockPos intake = start;
        var source = PumpSearch.source(point -> {
            var at = intake.offset(point.x(), point.height() * rise, point.z());
            if (!loaded(level, at)) return -1;
            var state = level.getBlockState(at);
            if (!(state.getBlock() instanceof LiquidBlock) || !state.getFluidState().is(fluid)) return -1;
            return state.getFluidState().isSource() ? 0 : Math.max(1, state.getValue(LiquidBlock.LEVEL));
        });
        if (source == null) return null;
        return new PumpSource(intake.offset(source.x(), rise * source.height(), source.z()), id, 1000, null, null);
    }

    boolean collect(ServerLevel level, PumpTank tank) {
        if (amount > tank.room(fluid) || !loaded(level, pos)) return false;
        if (externalSide != null) {
            if (ExternalIntake.draw(level, pos, externalSide, fluid, amount, false) == null) return false;
            tank.add(fluid, amount);
        } else if (port != null) {
            if (level.getBlockEntity(pos) != port || !fluid.equals(port.fluidId())) return false;
            long moved = port.drain(fluid, amount, false);
            if (moved <= 0 || moved > amount) return false;
            tank.add(fluid, (int)moved);
        } else {
            var source = level.getFluidState(pos);
            if (!(level.getBlockState(pos).getBlock() instanceof LiquidBlock) || !source.isSource()
                    || !BuiltInRegistries.FLUID.getKey(source.getType()).toString().equals(fluid)
                    || !level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState())) return false;
            tank.add(fluid, 1000);
        }
        return true;
    }
}
