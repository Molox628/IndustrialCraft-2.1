package ic2.port.neoforge.fluids;

import ic2.port.rotors.BarrelWater;
import java.util.function.LongPredicate;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidInstance;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;
import net.neoforged.neoforge.transfer.transaction.Transaction;

final class NeoWater extends BarrelWater {
    NeoWater() { super(FluidInstance.BUCKET_VOLUME); }

    private static ResourceHandler<FluidResource> find(SimpleContainer item) {
        var access=ItemAccess.forHandlerIndexStrict(VanillaContainerWrapper.ofUncached(item),0);
        return access.getCapability(Capabilities.Fluid.ITEM);
    }

    @Override protected long water(SimpleContainer item) {
        var handler=find(item);
        if (handler==null) return 0;
        long amount=0;
        for (int i=0;i<handler.size();i++) {
            var resource=handler.getResource(i);
            if (resource.isEmpty() || resource.getFluid()!=Fluids.WATER) continue;
            long next=handler.getAmountAsLong(i);
            if (!resource.isComponentsPatchEmpty() || next<0 || next>Long.MAX_VALUE-amount) return -1;
            amount+=next;
        }
        return amount;
    }

    @Override protected long draw(SimpleContainer item,long maximum,LongPredicate approve) {
        if (Transaction.getLifecycle()!=Transaction.Lifecycle.NONE) return 0;
        var storage=find(item);
        if (storage==null) return 0;
        try (var tx=Transaction.openRoot()) {
            int moved=storage.extract(FluidResource.of(Fluids.WATER),Math.toIntExact(maximum),tx);
            if (approve.test(moved)) tx.commit();
            return moved;
        }
    }
}
