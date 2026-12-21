package ic2test.cells;

import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;

/** One modded flask with a non-integral mB tail, a rate limiter and optional tagged water. */
record FabricWaterProbe(ContainerItemContext context) implements Storage<FluidVariant>, StorageView<FluidVariant> {
    private static final long UNIT=FluidConstants.BUCKET/1000;

    static void install() {
        FluidStorage.ITEM.registerFallback((item,context)->
                TerrainProbe.FLASK.equals(BuiltInRegistries.ITEM.getKey(item.getItem())) ? new FabricWaterProbe(context) : null);
    }

    private ItemStack held() { return context.getItemVariant().toStack(); }
    @Override public long getCapacity() { return 8000*UNIT; }
    @Override public long getAmount() { return TerrainProbe.volume(held())*UNIT+13; }
    @Override public FluidVariant getResource() {
        return FluidVariant.of(Fluids.WATER,TerrainProbe.patch(held()));
    }
    @Override public boolean isResourceBlank() { return false; }
    @Override public Iterator<StorageView<FluidVariant>> iterator() {
        return List.<StorageView<FluidVariant>>of(this).iterator();
    }
    @Override public long insert(FluidVariant variant,long limit,TransactionContext tx) { return 0; }
    @Override public long extract(FluidVariant variant,long limit,TransactionContext tx) {
        if (!variant.equals(getResource()) || limit<=0) return 0;
        var old=held();
        int moved=Math.min(TerrainProbe.limit(old),(int)Math.min(TerrainProbe.volume(old),limit/UNIT));
        if (moved==0) return 0;
        var result=TerrainProbe.remaining(old,TerrainProbe.volume(old)-moved);
        return context.exchange(ItemVariant.of(result),1,tx)==1 ? moved*UNIT : 0;
    }
}
