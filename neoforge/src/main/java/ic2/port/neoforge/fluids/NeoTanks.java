package ic2.port.neoforge.fluids;

import ic2.port.transport.NativeTank;
import ic2.port.transport.ExternalTank;
import java.util.Objects;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidInstance;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/** Six sided views and an optional unsided view all share one transaction journal. */
public final class NeoTanks extends SnapshotJournal<NativeTank.Snapshot> {
    private static final long UNIT = NativeTank.unitsPerMilliBucket(FluidInstance.BUCKET_VOLUME);
    private final NativeTank tank;
    private final Face[] faces = new Face[7];

    public static void register(IEventBus bus) {
        ExternalTank.register(NeoTankAccess::find, (level, pos) ->
                ((net.neoforged.neoforge.common.extensions.ILevelExtension) level).invalidateCapabilities(pos));
        bus.addListener(NeoTanks::capabilities);
    }

    private static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlock(Capabilities.Fluid.BLOCK, (level, pos, state, entity, side) -> {
            var first = NativeTank.bind(level,pos,entity,side,false,NeoTanks.class,NeoTanks::new);
            var second = NativeTank.bind(level,pos,entity,side,true,NeoTanks.class,NeoTanks::new);
            if (first == null) return second == null ? null : second.face(entity,side);
            if (second == null) return first.face(entity,side);
            return new net.neoforged.neoforge.transfer.CombinedResourceHandler<>(
                    java.util.List.of(first.face(entity,side),second.face(entity,side)));
        }, NativeTank.blocks());
    }

    private NeoTanks(NativeTank tank) { this.tank = tank; }

    private Face face(BlockEntity endpoint, Direction side) {
        if (!tank.local(endpoint)) return new Face(endpoint,side);
        int i = side == null ? 6 : side.ordinal();
        if (faces[i] == null) faces[i] = new Face(endpoint,side);
        return faces[i];
    }

    private final class Face implements ResourceHandler<FluidResource> {
        private final NativeTank.View view;
        Face(BlockEntity endpoint, Direction side) { view = tank.new View(endpoint,side); }

        @Override public int size() { return 1; }
        @Override public FluidResource getResource(int index) {
            Objects.checkIndex(index, size());
            var fluid = view.fluid();
            return fluid == Fluids.EMPTY ? FluidResource.EMPTY : FluidResource.of(fluid);
        }
        @Override public long getAmountAsLong(int index) {
            Objects.checkIndex(index, size());
            return view.amount() * UNIT;
        }
        @Override public long getCapacityAsLong(int index, FluidResource resource) {
            Objects.checkIndex(index, size());
            return resource.isComponentsPatchEmpty() ? view.capacity() * UNIT : 0;
        }
        @Override public boolean isValid(int index, FluidResource resource) {
            Objects.checkIndex(index, size());
            return !resource.isEmpty() && resource.isComponentsPatchEmpty() && view.accepts(resource.getFluid());
        }
        @Override public int insert(int index, FluidResource resource, int amount, TransactionContext tx) {
            Objects.checkIndex(index, size());
            TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
            if (!resource.isComponentsPatchEmpty()) return 0;
            return Math.toIntExact(view.insert(resource.getFluid(), amount / UNIT, () -> updateSnapshots(tx)) * UNIT);
        }
        @Override public int extract(int index, FluidResource resource, int amount, TransactionContext tx) {
            Objects.checkIndex(index, size());
            TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
            if (!resource.isComponentsPatchEmpty()) return 0;
            return Math.toIntExact(view.extract(resource.getFluid(), amount / UNIT, () -> updateSnapshots(tx)) * UNIT);
        }
    }

    @Override protected NativeTank.Snapshot createSnapshot() { return tank.snapshot(); }
    @Override protected void revertToSnapshot(NativeTank.Snapshot previous) { tank.rollback(previous); }
    @Override protected void onRootCommit(NativeTank.Snapshot previous) { tank.committed(); }
}
