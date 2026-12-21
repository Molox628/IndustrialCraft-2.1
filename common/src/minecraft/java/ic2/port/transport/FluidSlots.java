package ic2.port.transport;

import ic2.port.MachineContainers;
import ic2.port.fluids.NativeCells;
import ic2.port.logic.FluidContainers;
import ic2.port.logic.MachineCanner;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;

/** InvSlotConsumableLiquid's EmptyFullToOutput policy. Intermediate levels stay in place. */
public final class FluidSlots {
    private static String key(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    public static String contents(ItemStack stack) {
        if (stack.isEmpty()) return "";
        var cell = NativeCells.resolve().read(stack);
        if (cell != null) return cell.amount() > 0 && cell.patch().isEmpty()
                ? BuiltInRegistries.FLUID.getKey(cell.fluid()).toString() : "";
        String id = key(stack);
        if (id.endsWith("_cell")) return "";
        var portable = MachineCanner.PORTABLES.get(id);
        return portable == null ? FluidContainers.CELLS.getOrDefault(id,"") : portable.fluid();
    }

    public static boolean accepts(ItemStack stack, boolean filling, String fluid) {
        if (stack.isEmpty() || stack.getCount() > stack.getMaxStackSize()) return false;
        var cell = NativeCells.resolve().read(stack);
        if (cell != null) {
            // String-based reservoirs cannot keep fluid components. Keep these sealed.
            if (!cell.patch().isEmpty() || (filling ? cell.amount() == 1000 : cell.amount() == 0)) return false;
            if (fluid.isEmpty()) return true;
            var id = Identifier.tryParse(fluid);
            var type = id == null ? null : BuiltInRegistries.FLUID.getOptional(id).orElse(null);
            return type != null && type != Fluids.EMPTY && (cell.amount() == 0 || type == cell.fluid());
        }
        String id = key(stack);
        if (id.endsWith("_cell")) return false;
        var portable = MachineCanner.PORTABLES.get(id);
        if (portable != null) {
            return stack.getCount() == 1 && (fluid.isEmpty() || portable.fluid().equals(fluid))
                    && MachineCanner.acceptsPortable(filling ? MachineCanner.FILL : MachineCanner.EMPTY,
                    id,MachineContainers.portableAmount(id,stack));
        }
        if (filling) return id.equals("minecraft:bucket")
                && (fluid.isEmpty() || !FluidContainers.fill(id,fluid).isEmpty());
        var stored = FluidContainers.CELLS.get(id);
        return stored != null && (fluid.isEmpty() || fluid.equals(stored));
    }

    /** Caller owns a local tank and commits exactly the returned volume before yielding. */
    public static int exchange(Container inventory, int slot, int out, boolean filling, String fluid, int limit) {
        var transfer = prepare(inventory,slot,out,filling,fluid,limit);
        if (transfer == null) return 0;
        transfer.apply().run();
        return transfer.volume();
    }

    public static MachineCanner.Transfer prepare(Container inventory, int slot, int out, boolean filling,
                                                 String fluid, int limit) {
        ItemStack input = inventory.getItem(slot);
        if (limit <= 0 || fluid.isEmpty() || !accepts(input,filling,fluid)) return null;
        String id = key(input);
        var portable = MachineCanner.PORTABLES.get(id);
        var cells = NativeCells.resolve();
        var cell = cells.read(input);
        int moved;
        boolean finished;
        ItemStack changed;
        if (cell != null) {
            moved = Math.min(limit, filling ? 1000 - cell.amount() : cell.amount());
            int next = filling ? cell.amount() + moved : cell.amount() - moved;
            finished = next == 0 || next == 1000;
            var type = BuiltInRegistries.FLUID.getOptional(Identifier.parse(fluid)).orElseThrow();
            changed = cells.write(input,type,DataComponentPatch.EMPTY,next);
        } else if (portable != null) {
            int amount = MachineContainers.portableAmount(id,input);
            moved = Math.min(limit, filling ? portable.capacity()-amount : amount);
            if (moved <= 0) return null;
            int next = filling ? amount + moved : amount - moved;
            finished = filling ? next == portable.capacity() : next == 0;
            changed = MachineContainers.withPortableAmount(input,next);
        } else {
            moved = MachineCanner.BUCKET;
            if (limit < moved) return null;
            String result = filling ? FluidContainers.fill(id,fluid) : "minecraft:bucket";
            var item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(result)).orElse(null);
            if (item == null) return null;
            changed = input.transmuteCopy(item,1);
            finished = true;
        }
        if (changed.isEmpty()) return null;
        var output = inventory.getItem(out);
        if (!finished && input.getCount() != 1) return null;
        if (finished && !output.isEmpty() && (portable != null || !ItemStack.isSameItemSameComponents(output,changed)
                || output.getCount() >= Math.min(changed.getMaxStackSize(),inventory.getMaxStackSize(changed)))) return null;
        return new MachineCanner.Transfer(fluid,moved,() -> {
            if (!finished) inventory.setItem(slot,changed);
            else {
                inventory.removeItem(slot,1);
                if (output.isEmpty()) inventory.setItem(out,changed);
                else output.grow(1);
            }
            inventory.setChanged();
        });
    }

    public static void process(Container inventory, int slot, boolean filling, Reservoir tank) {
        ItemStack input = inventory.getItem(slot);
        if (input.isEmpty()) return;
        String fluid = filling ? tank.fluidId() : contents(input);
        int possible = (int)(filling ? tank.amount() : tank.fill(fluid,Integer.MAX_VALUE,true));
        int moved = exchange(inventory,slot,slot+1,filling,fluid,possible);
        if (moved == 0) return;
        if (filling) tank.drain(fluid,moved,false);
        else tank.fill(fluid,moved,false);
    }

    private FluidSlots() {}
}
