package ic2test.cells;

import java.util.function.Consumer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.fluid.FluidStacksResourceHandler;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidInstance;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;
import net.neoforged.neoforge.transfer.transaction.Transaction;

final class NeoTanksProbe extends TankProbe<ResourceHandler<FluidResource>,Transaction> {
    private static final FluidStacksResourceHandler FOREIGN_TANK = new FluidStacksResourceHandler(2,2000) {
        @Override public int extract(int index, FluidResource fluid, int maximum, TransactionContext tx) {
            return super.extract(index,fluid,index==1?(int)allowance(maximum):maximum,tx);
        }
        @Override public int insert(int index, FluidResource fluid, int maximum, TransactionContext tx) {
            return super.insert(index,fluid,index==1?(int)allowance(maximum):maximum,tx);
        }
    };

    static void registerSample(net.neoforged.neoforge.registries.RegisterEvent event) {
        event.register(net.minecraft.core.registries.Registries.FLUID,SAMPLE_ID,SampleFluid::new);
    }

    static void install(RegisterCapabilitiesEvent event) {
        event.registerBlock(Capabilities.Fluid.BLOCK,(level,pos,state,entity,side) ->
                externalOpen && pos.equals(FOREIGN) && side==Direction.WEST ? FOREIGN_TANK : null,Blocks.DROPPER);
    }

    @Override void setup(Fluid type,int amountMb) {
        FOREIGN_TANK.set(0, FluidResource.of(Fluids.WATER,PATCH),2000);
        FOREIGN_TANK.set(1, FluidResource.of(type),amountMb);
    }
    @Override Fluid foreignFluid() { return FOREIGN_TANK.getResource(1).getFluid(); }
    @Override long foreignAmount() {
        check(!FOREIGN_TANK.getResource(0).isComponentsPatchEmpty() && FOREIGN_TANK.getAmountAsLong(0)==2000,
                "foreign tagged fluid changed");
        return FOREIGN_TANK.getAmountAsLong(1);
    }
    @Override long insertTagged(ResourceHandler<FluidResource> to, Fluid fluid, long amount, Transaction tx) {
        return to.insert(0,FluidResource.of(fluid,PATCH),Math.toIntExact(amount),tx);
    }

    static void verify(ServerLevel level) { new NeoTanksProbe().run(level); }
    private NeoTanksProbe() { super(FluidInstance.BUCKET_VOLUME,Integer.MAX_VALUE); }

    @Override ResourceHandler<FluidResource> lookup(ServerLevel level, net.minecraft.core.BlockPos pos, Direction side) {
        return Capabilities.Fluid.BLOCK.getCapability(level,pos,null,null,side);
    }

    @Override Reading read(ResourceHandler<FluidResource> handler) {
        check(handler.size()==1,"NeoForge resource count");
        var full=handler.getResource(0);
        return new Reading(full.getFluid(),handler.getAmountAsLong(0),handler.getCapacityAsLong(0,full));
    }

    @Override void transaction(Transaction parent, boolean commit, Consumer<Transaction> action) {
        try (var tx=Transaction.open(parent)) {
            action.accept(tx);
            if (commit) tx.commit();
        }
    }

    @Override long extract(ResourceHandler<FluidResource> from,Fluid fluid,boolean tagged,long amount,Transaction tx) {
        return from.extract(tagged?FluidResource.of(fluid,PATCH):FluidResource.of(fluid),Math.toIntExact(amount),tx);
    }
    @Override long insert(ResourceHandler<FluidResource> to,Fluid fluid,long amount,Transaction tx) {
        return to.insert(FluidResource.of(fluid),Math.toIntExact(amount),tx);
    }
    @Override long fillCell(SimpleContainer cell,Fluid fluid,long amount,Transaction tx) {
        var access=ItemAccess.forHandlerIndexStrict(VanillaContainerWrapper.ofUncached(cell),0);
        return access.getCapability(Capabilities.Fluid.ITEM).insert(0,FluidResource.of(fluid),Math.toIntExact(amount),tx);
    }
}
