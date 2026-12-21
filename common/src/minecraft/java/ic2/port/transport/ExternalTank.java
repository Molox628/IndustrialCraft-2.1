package ic2.port.transport;

import ic2.api.transport.FluidPort;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/**
 * A sided foreign storage is borrowed only for the duration of one operation.
 * IC2 endpoints retain their own side/cover checks and never enter this fallback.
 */
public final class ExternalTank {
    @FunctionalInterface public interface Lookup {
        Storage find(ServerLevel level, BlockPos pos, Direction side);
    }

    public interface Storage {
        /** Simple variants only. FluidPort cannot represent fluid components. */
        Iterable<Fluid> contents();
        /** Null approval means simulation. Otherwise commit only an exact offer after approval. */
        int exchange(Fluid fluid, boolean pull, int maximumMb, BooleanSupplier approve);
    }

    private static Lookup lookup;
    private static BiConsumer<ServerLevel,BlockPos> invalidate;
    private static final ThreadLocal<Boolean> BUSY = ThreadLocal.withInitial(() -> false);

    public static void register(Lookup backend, BiConsumer<ServerLevel,BlockPos> onChange) {
        lookup = backend;
        invalidate = onChange;
    }

    public static void changed(Level level, BlockPos pos) {
        if (invalidate != null && level instanceof ServerLevel server) invalidate.accept(server, pos);
    }

    private static BlockEntity tile(ServerLevel level, BlockPos pos) {
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? null : chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK);
    }

    static boolean connected(Level world, BlockPos pos, Direction face) {
        if (lookup == null || !(world instanceof ServerLevel level) || !level.getServer().isSameThread()
                || BUSY.get()) return false;
        var other = tile(level,pos);
        if (other == null || other.isRemoved() || other instanceof FluidPort) return false;
        BUSY.set(true);
        try {
            return lookup.find(level, pos, face) != null;
        } finally {
            BUSY.remove();
        }
    }

    public static int transfer(FluidPort local, Direction side, boolean pull, int max, boolean simulate) {
        return local instanceof BlockEntity owner ? transfer(owner,local,side,pull,max,simulate) : 0;
    }

    /** Accept a portion of a freshly generated batch. The producer accounts for the remainder. */
    public static int emit(BlockEntity owner, Direction side, String fluid, int maximum) {
        if (maximum <= 0 || fluid.isEmpty()) return 0;
        var batch = new Reservoir(maximum);
        batch.fill(fluid,maximum,false);
        return transfer(owner,batch,side,false,maximum,false);
    }

    /** A regulated internal output may only be drained by its machine's own scheduler. */
    public static Reservoir.Outlet outlet(BlockEntity owner, Reservoir internal, Direction side) {
        if (!connected(owner.getLevel(),owner.getBlockPos().relative(side),side.getOpposite())) return null;
        return (max,simulate) -> transfer(owner,internal,side,false,max,simulate);
    }

    private static int transfer(BlockEntity owner, FluidPort local, Direction side, boolean pull, int max, boolean simulate) {
        if (max <= 0 || side == null || lookup == null
                || !(owner.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || BUSY.get() || owner.isRemoved()) return 0;
        var pos = owner.getBlockPos().relative(side);
        var other = tile(level, pos);
        if (other == null || other instanceof FluidPort || other.isRemoved()) return 0;
        if (!pull && local.fluidId().isEmpty()) return 0;
        BUSY.set(true);
        try {
            var storage = lookup.find(level, pos, side.getOpposite());
            if (storage == null) return 0;
            if (!pull) return move(local, owner, level, side, other, storage,
                    NativeTank.resolve(local.fluidId()), false, max, simulate);
            for (var fluid : storage.contents()) {
                int moved = move(local, owner, level, side, other, storage, fluid, true, max, simulate);
                if (moved > 0) return moved;
            }
            return 0;
        } finally {
            BUSY.remove();
        }
    }

    private static int move(FluidPort local, BlockEntity owner, ServerLevel level, Direction side,
                            BlockEntity foreign, Storage storage, Fluid fluid, boolean pull, int max, boolean simulate) {
        if (fluid == Fluids.EMPTY) return 0;
        String id = NativeTank.id(fluid);
        if (id.isEmpty()) return 0;
        long room = pull ? local.fill(id,max,true) : local.drain(id,max,true);
        if (room <= 0 || room > max) return 0;
        int offered = storage.exchange(fluid,pull,(int)room,null);
        if (offered <= 0 || offered > room) return 0;
        if (simulate) return offered;

        // Repeat the lookup and offer. Reserve the foreign side first, then validate both block
        // identities and the local endpoint again before its single, non-transactional change.
        var current = lookup.find(level,foreign.getBlockPos(),side.getOpposite());
        if (current == null) return 0;
        return current.exchange(fluid,pull,offered,() -> {
            if (owner.isRemoved() || foreign.isRemoved() || tile(level,owner.getBlockPos()) != owner
                    || tile(level,foreign.getBlockPos()) != foreign
                    || local instanceof TransportEntity unit && (!unit.isInput(side)
                    || TransportContent.isPipe(unit.getBlockState()) && unit.covered(side) != pull)) return false;
            long ready = pull ? local.fill(id,offered,true) : local.drain(id,offered,true);
            if (ready != offered) return false;
            long moved = pull ? local.fill(id,offered,false) : local.drain(id,offered,false);
            if (moved != offered) throw new IllegalStateException("IC2 port changed its simulated transfer amount");
            return true;
        });
    }

    private ExternalTank() {}
}
