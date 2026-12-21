package ic2test.cells;

import java.util.function.Consumer;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.SingleFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;

final class FabricTanksProbe extends TankProbe<Storage<FluidVariant>,Transaction> {
    private static final long UNIT = FluidConstants.BUCKET/1000;
    private static final SingleFluidStorage MARKED = SingleFluidStorage.withFixedCapacity(1000*UNIT,()->{});
    private static final SingleFluidStorage FOREIGN_TANK = new SingleFluidStorage() {
        @Override protected long getCapacity(FluidVariant fluid) { return 2000*UNIT; }
        @Override public long extract(FluidVariant fluid, long maximum, TransactionContext tx) {
            return super.extract(fluid,allowance(maximum),tx);
        }
        @Override public long insert(FluidVariant fluid, long maximum, TransactionContext tx) {
            return super.insert(fluid,allowance(maximum),tx);
        }
    };

    static void install() {
        net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.FLUID,
                SAMPLE_ID,new SampleFluid());
        var storage = new CombinedStorage<FluidVariant,SingleFluidStorage>(java.util.List.of(MARKED,FOREIGN_TANK));
        FluidStorage.SIDED.registerForBlocks((level,pos,state,entity,side) ->
                externalOpen && pos.equals(FOREIGN) && side==Direction.WEST ? storage : null,Blocks.DROPPER);
    }

    @Override void setup(Fluid type,int amountMb) {
        MARKED.variant=FluidVariant.of(Fluids.WATER,PATCH);
        MARKED.amount=1000*UNIT;
        FOREIGN_TANK.variant=FluidVariant.of(type);
        FOREIGN_TANK.amount=amountMb*UNIT+13;
    }
    @Override Fluid foreignFluid() { return FOREIGN_TANK.variant.getFluid(); }
    @Override long foreignAmount() {
        check(MARKED.variant.hasComponents() && MARKED.amount==1000*UNIT,"foreign tagged fluid changed");
        check(FOREIGN_TANK.amount % UNIT == 13,"lost fractional droplet remainder");
        return FOREIGN_TANK.amount/UNIT;
    }
    @Override long insertTagged(Storage<FluidVariant> to,Fluid fluid,long amount,Transaction tx) {
        return to.insert(FluidVariant.of(fluid,PATCH),amount,tx);
    }

    static void verify(ServerLevel level) { new FabricTanksProbe().run(level); }
    private FabricTanksProbe() { super(FluidConstants.BUCKET,Long.MAX_VALUE); }

    @Override Storage<FluidVariant> lookup(ServerLevel level, net.minecraft.core.BlockPos pos, Direction side) {
        return FluidStorage.SIDED.find(level,pos,side);
    }

    @Override Reading read(Storage<FluidVariant> handler) {
        var views=handler.iterator();
        var only=views.next();
        check(!views.hasNext(),"Fabric view");
        check(only.isResourceBlank()==only.getResource().isBlank(),"Fabric blank state");
        return new Reading(only.getResource().getFluid(),only.getAmount(),only.getCapacity());
    }

    @Override void transaction(Transaction parent, boolean commit, Consumer<Transaction> action) {
        try (var tx=parent==null ? Transaction.openOuter() : Transaction.openNested(parent)) {
            action.accept(tx);
            if (commit) tx.commit();
        }
    }

    @Override long extract(Storage<FluidVariant> from,Fluid fluid,boolean tagged,long amount,Transaction tx) {
        return from.extract(tagged?FluidVariant.of(fluid,PATCH):FluidVariant.of(fluid),amount,tx);
    }
    @Override long insert(Storage<FluidVariant> to,Fluid fluid,long amount,Transaction tx) {
        return to.insert(FluidVariant.of(fluid),amount,tx);
    }
    @Override long fillCell(SimpleContainer cell,Fluid fluid,long amount,Transaction tx) {
        var context=ContainerItemContext.ofSingleSlot(new SingleStackStorage() {
            @Override protected ItemStack getStack() { return cell.getItem(0); }
            @Override protected void setStack(ItemStack stack) { cell.setItem(0,stack); }
        });
        return context.find(FluidStorage.ITEM).insert(FluidVariant.of(fluid),amount,tx);
    }
}
