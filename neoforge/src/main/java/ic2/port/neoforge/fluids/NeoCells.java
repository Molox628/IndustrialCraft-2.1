package ic2.port.neoforge.fluids;

import ic2.port.fluids.ExternalCells;
import ic2.port.fluids.ExternalIntake;
import ic2.port.fluids.NativeCells;
import java.util.function.Predicate;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidInstance;
import net.neoforged.neoforge.transfer.ItemAccessResourceHandler;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;

/** Each exchange replaces one whole cell through NeoForge's transactional ItemAccess. */
public final class NeoCells extends ItemAccessResourceHandler<FluidResource> {
    private final NativeCells cells;

    public static void register(IEventBus bus) {
        NeoTanks.register(bus);
        ic2.port.rotors.BarrelWater.register(new NeoWater());
        ExternalIntake.register(NeoPump::draw);
        bus.addListener(NeoCells::capabilities);
    }

    private static void capabilities(RegisterCapabilitiesEvent event) {
        var cells = NativeCells.resolve();
        ExternalCells.register((level, pos, face) -> {
            var tank = Capabilities.Fluid.BLOCK.getCapability(level, pos, null, null, face);
            return tank == null ? null : (input, pour, ready) -> transfer(tank, cells, input, pour, ready);
        });
        var items = cells.all();
        event.registerItem(Capabilities.Fluid.ITEM, (stack, access) -> new NeoCells(cells, access), items.toArray(Item[]::new));
    }

    private static ItemStack transfer(ResourceHandler<FluidResource> tank, NativeCells cells, ItemStack input,
                                      boolean pour, Predicate<ItemStack> ready) {
        if (Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return null;
        var current = cells.read(input);
        if (current == null) return null;
        if (current.amount() == 0 || current.amount() < 1000 && !pour) {
            for (boolean marked : new boolean[] {false,true}) for (int slot = 0; slot < tank.size(); slot++) {
                var fluid = tank.getResource(slot);
                if (fluid.isEmpty() || fluid.isComponentsPatchEmpty() == marked) continue;
                int room = current.room(fluid.getFluid(),fluid.getComponentsPatch());
                if (room > 0 && tank.getAmountAsLong(slot)>0)
                    return manual(tank,cells,input,current,fluid,true,room,ready);
            }
        }
        if (current.amount() <= 0) return null;
        return manual(tank,cells,input,current,FluidResource.of(current.fluid(),current.patch()),false,current.amount(),ready);
    }

    private static ItemStack manual(ResourceHandler<FluidResource> tank, NativeCells cells, ItemStack input,
                                    NativeCells.State current, FluidResource fluid, boolean fill, int maximum,
                                    Predicate<ItemStack> ready) {
        try (var tx = Transaction.openRoot()) {
            int moved = fill ? tank.extract(fluid,maximum,tx) : tank.insert(fluid,maximum,tx);
            if (moved <= 0 || moved > maximum) return null;
            var result = cells.write(input,fluid.getFluid(),fluid.getComponentsPatch(),
                    current.amount() + (fill ? moved : -moved));
            if (result.isEmpty() || !ready.test(result)) return null;
            tx.commit();
            return result;
        }
    }

    private NeoCells(NativeCells cells, ItemAccess access) {
        super(access.oneByOne(), 1);
        this.cells = cells;
    }

    @Override protected FluidResource getResourceFrom(ItemResource item, int slot) {
        if (item.isEmpty()) return FluidResource.EMPTY;
        var value = cells.read(item.toStack());
        return value == null || value.amount() == 0 ? FluidResource.EMPTY
                : FluidResource.of(value.fluid(),value.patch());
    }

    @Override protected int getAmountFrom(ItemResource item, int slot) {
        if (item.isEmpty()) return 0;
        var value = cells.read(item.toStack());
        return value == null ? 0 : value.amount();
    }

    @Override public boolean isValid(int slot, FluidResource resource) {
        return !resource.isEmpty() && NativeCells.valid(resource.getFluid(),resource.getComponentsPatch());
    }

    @Override protected int getCapacity(int slot, FluidResource resource) { return FluidInstance.BUCKET_VOLUME; }

    @Override protected ItemResource update(ItemResource item, int slot, FluidResource fluid, int amount) {
        if (item.isEmpty() || fluid.isEmpty()) return ItemResource.EMPTY;
        var source = item.toStack();
        var current = cells.read(source);
        if (current == null || current.amount() > 0 && !current.matches(fluid.getFluid(),fluid.getComponentsPatch()))
            return ItemResource.EMPTY;
        var result = cells.write(source,fluid.getFluid(),fluid.getComponentsPatch(),amount);
        return result.isEmpty() ? ItemResource.EMPTY : ItemResource.of(result);
    }
}
