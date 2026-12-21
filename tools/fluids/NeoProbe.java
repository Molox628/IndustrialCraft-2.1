package ic2test.cells;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.fluid.FluidStacksResourceHandler;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@Mod("ic2_cell_probe")
public final class NeoProbe extends Probe {
    private final FluidStacksResourceHandler tank = new FluidStacksResourceHandler(2, 2000) {
        @Override public int extract(int index, FluidResource fluid, int maximum, TransactionContext tx) {
            return super.extract(index, fluid, (int)limit(maximum), tx);
        }
    };

    public NeoProbe(IEventBus bus) {
        register();
        bus.addListener(NeoTanksProbe::registerSample);
        bus.addListener(this::capabilities);
    }

    private void capabilities(RegisterCapabilitiesEvent event) {
        NeoTanksProbe.install(event);
        NeoItemsProbe.install(event);
        NeoWaterProbe.install(event);
        event.registerBlock(Capabilities.Fluid.BLOCK, (level, pos, state, entity, side) ->
                offer(pos, side, level.getGameTime()) ? tank : null, Blocks.BARREL);
    }

    @Override void prepareStorage(ServerLevel level) {
        NeoTanksProbe.verify(level);
        NeoItemsProbe.verify(level);
        tank.set(0, FluidResource.of(Fluids.WATER, TankProbe.PATCH), 1000);
        tank.set(1, FluidResource.of(Fluids.WATER), 1377);
    }

    @Override long storedMb() {
        if (tank.getAmountAsLong(0) != 1000 || tank.getResource(0).isComponentsPatchEmpty()) return -1;
        return tank.getAmountAsLong(1);
    }

    @Override long transfer(SimpleContainer slot, Fluid fluid, boolean insert, int amount, boolean commit,
                            net.minecraft.core.component.DataComponentPatch patch) {
        var access = ItemAccess.forHandlerIndexStrict(VanillaContainerWrapper.ofUncached(slot), 0);
        var handler = access.getCapability(Capabilities.Fluid.ITEM);
        if (handler == null) throw new AssertionError("Missing fluid capability for " + slot.getItem(0));
        var resource = FluidResource.of(fluid,patch);
        try (var tx = Transaction.openRoot()) {
            int moved;
            try (var child = Transaction.open(tx)) {
                moved = insert ? handler.insert(0, resource, amount, child) : handler.extract(0, resource, amount, child);
                child.commit();
            }
            if (commit) tx.commit();
            return moved;
        }
    }
}
