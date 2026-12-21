package ic2.port.fabric.fluids;

import ic2.port.rotors.BarrelWater;
import java.util.function.LongPredicate;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;

final class FabricWater extends BarrelWater {
    FabricWater() { super(FluidConstants.BUCKET); }

    private static Storage<FluidVariant> find(SimpleContainer item) {
        return ContainerItemContext.ofSingleSlot(new SingleStackStorage() {
            @Override protected ItemStack getStack() { return item.getItem(0); }
            @Override protected void setStack(ItemStack stack) { item.setItem(0,stack); }
        }).find(FluidStorage.ITEM);
    }

    @Override protected long water(SimpleContainer item) {
        var storage=find(item);
        if (storage==null) return 0;
        long amount=0;
        for (var view:storage.nonEmptyViews()) {
            var resource=view.getResource();
            if (resource.getFluid()!=Fluids.WATER) continue;
            long next=view.getAmount();
            if (resource.hasComponents() || next<0 || next>Long.MAX_VALUE-amount) return -1;
            amount+=next;
        }
        return amount;
    }

    @Override protected long draw(SimpleContainer item,long maximum,LongPredicate approve) {
        if (Transaction.getLifecycle()!=Transaction.Lifecycle.NONE) return 0;
        var storage=find(item);
        if (storage==null || !storage.supportsExtraction()) return 0;
        try (var tx=Transaction.openOuter()) {
            long moved=storage.extract(FluidVariant.of(Fluids.WATER),maximum,tx);
            if (approve.test(moved)) tx.commit();
            return moved;
        }
    }
}
