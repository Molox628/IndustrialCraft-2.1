package ic2.port.fabric.fluids;

import ic2.port.transport.NativeTank;
import ic2.port.transport.ExternalTank;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;

/** Fabric measures droplets. Every accepted operation moves an integral number of mB. */
public final class FabricTanks extends SnapshotParticipant<NativeTank.Snapshot> {
    private static final long UNIT = NativeTank.unitsPerMilliBucket(FluidConstants.BUCKET);
    private final NativeTank tank;
    private final Face[] faces = new Face[7];

    public static void register() {
        ExternalTank.register(FabricTankAccess::find, null);
        FluidStorage.SIDED.registerForBlocks((level, pos, state, entity, side) -> {
            var first = NativeTank.bind(level,pos,entity,side,false,FabricTanks.class,FabricTanks::new);
            var second = NativeTank.bind(level,pos,entity,side,true,FabricTanks.class,FabricTanks::new);
            if (first == null) return second == null ? null : second.face(entity,side);
            if (second == null) return first.face(entity,side);
            return new net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage<>(
                    java.util.List.of(first.face(entity,side),second.face(entity,side)));
        }, NativeTank.blocks());
    }

    private FabricTanks(NativeTank tank) { this.tank = tank; }

    private Face face(BlockEntity endpoint, Direction side) {
        if (!tank.local(endpoint)) return new Face(endpoint,side);
        int i = side == null ? 6 : side.ordinal();
        if (faces[i] == null) faces[i] = new Face(endpoint,side);
        return faces[i];
    }

    /** Face restrictions remain live when the caller caches a view. */
    private final class Face implements SingleSlotStorage<FluidVariant> {
        private final NativeTank.View view;
        Face(BlockEntity endpoint, Direction side) { view = tank.new View(endpoint,side); }

        @Override public boolean supportsInsertion() { return view.canInsert(); }
        @Override public boolean supportsExtraction() { return view.canExtract(); }
        @Override public boolean isResourceBlank() { return view.fluid() == Fluids.EMPTY; }
        @Override public FluidVariant getResource() {
            var fluid = view.fluid();
            return fluid == Fluids.EMPTY ? FluidVariant.blank() : FluidVariant.of(fluid);
        }
        @Override public long getAmount() { return view.amount() * UNIT; }
        @Override public long getCapacity() { return view.capacity() * UNIT; }

        @Override public long insert(FluidVariant resource, long maximum, TransactionContext tx) {
            StoragePreconditions.notBlankNotNegative(resource, maximum);
            if (resource.hasComponents()) return 0;
            return view.insert(resource.getFluid(), maximum / UNIT, () -> updateSnapshots(tx)) * UNIT;
        }
        @Override public long extract(FluidVariant resource, long maximum, TransactionContext tx) {
            StoragePreconditions.notBlankNotNegative(resource, maximum);
            if (resource.hasComponents()) return 0;
            return view.extract(resource.getFluid(), maximum / UNIT, () -> updateSnapshots(tx)) * UNIT;
        }
    }

    @Override protected NativeTank.Snapshot createSnapshot() { return tank.snapshot(); }
    @Override protected void readSnapshot(NativeTank.Snapshot previous) { tank.rollback(previous); }
    @Override protected void onFinalCommit() { tank.committed(); }
}
