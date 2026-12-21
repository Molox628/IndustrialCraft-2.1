package ic2test.cells;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.ItemAccessResourceHandler;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/** The same third-party flask, backed by NeoForge's transactional ItemAccess. */
final class NeoWaterProbe extends ItemAccessResourceHandler<FluidResource> {
    static void install(RegisterCapabilitiesEvent event) {
        event.registerItem(Capabilities.Fluid.ITEM,(item,access)->new NeoWaterProbe(access),
                BuiltInRegistries.ITEM.getOptional(TerrainProbe.FLASK).orElseThrow());
    }
    private NeoWaterProbe(ItemAccess access) { super(access.oneByOne(),1); }
    @Override protected FluidResource getResourceFrom(ItemResource item,int index) {
        return getAmountFrom(item,index)==0 ? FluidResource.EMPTY : FluidResource.of(Fluids.WATER,TerrainProbe.patch(item.toStack()));
    }
    @Override protected int getAmountFrom(ItemResource item,int index) {
        return item.isEmpty() ? 0 : TerrainProbe.volume(item.toStack());
    }
    @Override protected int getCapacity(int index,FluidResource fluid) { return 8000; }
    @Override protected ItemResource update(ItemResource item,int index,FluidResource fluid,int amount) {
        return ItemResource.of(TerrainProbe.remaining(item.toStack(),amount));
    }
    @Override public int extract(int index,FluidResource fluid,int amount,TransactionContext tx) {
        int limit=TerrainProbe.limit(itemAccess.getResource().toStack());
        return super.extract(index,fluid,Math.min(limit,amount),tx);
    }
}
