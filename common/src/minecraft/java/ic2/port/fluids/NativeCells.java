package ic2.port.fluids;

import ic2.port.crops.CropCell;
import ic2.port.logic.FluidContainers;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/** Registry objects are resolved after both registries have been bound. Quantities are integral mB. */
public record NativeCells(Item empty, Map<Item, Fluid> contents, Map<Fluid, Item> containers) {
    private static final class Holder { static final NativeCells CELLS = create(); }
    public static NativeCells resolve() { return Holder.CELLS; }
    private static Item item(String path) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("ic2", path)).orElseThrow();
    }
    private static NativeCells create() {
        Map<Item, Fluid> contents = new HashMap<>();
        Map<Fluid, Item> containers = new HashMap<>();
        FluidContainers.CELLS.forEach((itemId, fluidId) -> {
            if (!itemId.endsWith("_cell")) return;
            var item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(itemId)).orElseThrow();
            var fluid = BuiltInRegistries.FLUID.getOptional(Identifier.parse(fluidId)).orElseThrow();
            contents.put(item, fluid);
            containers.put(fluid, item);
        });
        return new NativeCells(item("fluid_cell"), Map.copyOf(contents), Map.copyOf(containers));
    }
    public Set<Item> all() {
        var items = new HashSet<>(contents.keySet());
        items.add(empty);
        items.add(item("partial_water_cell"));
        items.add(item("partial_weed_ex_cell"));
        items.add(UniversalCell.item.get());
        return Set.copyOf(items);
    }
    /** The ordered catalog covers the base game. Append other registered fluids in stable registry-name order. */
    public java.util.stream.Stream<ItemStack> addonCells() {
        return BuiltInRegistries.FLUID.keySet().stream().sorted(java.util.Comparator.comparing(Identifier::toString))
                .map(BuiltInRegistries.FLUID::getValue)
                .filter(type -> type != Fluids.EMPTY && !containers.containsKey(type))
                .map(type -> write(new ItemStack(empty),type,DataComponentPatch.EMPTY,1000))
                .filter(stack -> !stack.isEmpty());
    }

    public static boolean valid(Fluid fluid, DataComponentPatch patch) {
        if (fluid == null || fluid == Fluids.EMPTY || patch == null) return false;
        var key = BuiltInRegistries.FLUID.getKey(fluid);
        return key != null && BuiltInRegistries.FLUID.getValue(key) == fluid
                && (patch.isEmpty() || patch.forget(t -> t.isTransient() || t == UniversalCell.data.get()).size() == patch.size());
    }
    public record State(Fluid fluid, DataComponentPatch patch, int amount) {
        private static final State EMPTY = new State(Fluids.EMPTY, DataComponentPatch.EMPTY, 0);
        public boolean matches(Fluid type, DataComponentPatch components) {
            return type == fluid && patch.equals(components);
        }
        public int room(Fluid type, DataComponentPatch components) {
            if (!valid(type, components) || amount > 0 && !matches(type, components)) return 0;
            return 1000 - amount;
        }
    }

    /** Null means an invalid, foreign or stale slot. Never turn one into an empty cell. */
    public State read(ItemStack source) {
        if (source.isEmpty() || source.getCount() > source.getMaxStackSize()) return null;
        var payload = source.get(UniversalCell.data.get());
        if (source.getItem() instanceof UniversalCell) {
            if (payload == null || payload.amount() < 1 || payload.amount() > 1000
                    || !valid(payload.fluid(), payload.components())) return null;
            return new State(payload.fluid(),payload.components(),payload.amount());
        }
        if (payload != null) return null;
        if (source.is(empty)) return State.EMPTY;
        if (source.getItem() instanceof CropCell) {
            int amount = CropCell.amount(source);
            if (amount <= 0) return null;
            var fluid = BuiltInRegistries.FLUID.getOptional(Identifier.parse(CropCell.fluid(source))).orElseThrow();
            return new State(fluid, DataComponentPatch.EMPTY, amount);
        }
        var fluid = contents.get(source.getItem());
        return fluid == null ? null : new State(fluid,DataComponentPatch.EMPTY,1000);
    }

    /** Build one replacement, preserving the shell's name and all unrelated data. */
    public ItemStack write(ItemStack source, Fluid fluid, DataComponentPatch patch, int amount) {
        if (amount < 0 || amount > 1000 || amount > 0 && !valid(fluid,patch)) return ItemStack.EMPTY;
        Item full = containers.get(fluid);
        boolean simple = patch.isEmpty() && full != null;
        var old = source.get(UniversalCell.data.get());
        var shell = source.copyWithCount(1);
        if (old != null) {
            shell.remove(UniversalCell.data.get());
            if (old.autoModel()) shell.set(DataComponents.ITEM_MODEL, shell.getItem().components().get(DataComponents.ITEM_MODEL));
        }
        if (source.getItem() instanceof CropCell) shell = CropCell.withAmount(source, 0);
        if (amount == 0) return shell.transmuteCopy(empty, 1);
        if (simple) {
            if (amount == 1000) return shell.transmuteCopy(full, 1);
            if (fluid == Fluids.WATER || FluidKind.WEED_EX == FluidContent.kind(fluid))
                return CropCell.withAmount(shell.transmuteCopy(full, 1), amount);
        }
        var result = shell.transmuteCopy(UniversalCell.item.get(), 1);
        boolean model = full != null && java.util.Objects.equals(result.get(DataComponents.ITEM_MODEL),
                result.getItem().components().get(DataComponents.ITEM_MODEL));
        if (model) result.set(DataComponents.ITEM_MODEL, full.components().get(DataComponents.ITEM_MODEL));
        result.set(UniversalCell.data.get(), new UniversalCell.Payload(fluid, amount, patch, model));
        return result;
    }
}
