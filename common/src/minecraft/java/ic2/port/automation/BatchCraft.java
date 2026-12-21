package ic2.port.automation;

import java.util.ArrayList;
import java.util.Arrays;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;

/** Samples select a recipe. Only separately validated, real ingredients can produce an item or a remainder. */
final class BatchCraft {
    private final AutomationEntity unit;
    private final ItemStack[] balanced = new ItemStack[9];
    private RecipeManager manager;
    private RecipeHolder<CraftingRecipe> recipe;
    private ItemStack preview = ItemStack.EMPTY;

    BatchCraft(AutomationEntity unit) {
        this.unit = unit;
        invalidate();
    }

    void invalidate() {
        manager = null;
        recipe = null;
        preview = ItemStack.EMPTY;
        Arrays.fill(balanced,ItemStack.EMPTY);
    }

    private ArrayList<ItemStack> pattern() {
        var slots = new ArrayList<ItemStack>(9);
        for (int i = 0; i < 9; i++) slots.add(unit.samples.getItem(i).copyWithCount(1));
        return slots;
    }

    private void refresh(ServerLevel level) {
        if (manager == level.recipeAccess()) return;
        manager = level.recipeAccess();
        var shape = CraftingInput.of(3,3,pattern());
        recipe = shape.isEmpty() ? null : manager.getRecipeFor(RecipeType.CRAFTING,shape,level).orElse(null);
        preview = recipe == null ? ItemStack.EMPTY : recipe.value().assemble(shape);
        String key = recipe == null ? "" : recipe.id().identifier().toString();
        if (!key.equals(unit.previous)) {
            unit.progress = 0;
            unit.previous = key;
            unit.setChanged();
        }
        Arrays.fill(balanced,ItemStack.EMPTY);
    }

    ItemStack preview(ServerLevel level) {
        refresh(level);
        return preview;
    }

    boolean accepts(ServerLevel level, int slot, ItemStack stack) {
        if (slot < 0 || slot >= 9 || stack.isEmpty() || unit.samples.getItem(slot).isEmpty()) return false;
        refresh(level);
        if (recipe == null) return false;
        if (ItemStack.isSameItemSameComponents(stack,unit.samples.getItem(slot))) return true;
        var grid = pattern();
        grid.set(slot,stack.copyWithCount(1));
        return recipe.value().matches(CraftingInput.of(3,3,grid),level);
    }

    /** Redistribute identical stacks over every compatible column, with the remainder in earlier columns. */
    void balance(ServerLevel level) {
        refresh(level);
        if (recipe == null) return;
        boolean changed = false;
        for (int i = 0; i < 9; i++) if (!ItemStack.matches(balanced[i],unit.getItem(i))) {
            changed = true;
            break;
        }
        if (!changed) return;
        boolean[] used = new boolean[9];
        int[] slots = new int[9];
        for (int i = 0; i < 9; i++) {
            ItemStack source = unit.getItem(i);
            if (used[i] || source.isEmpty()) continue;
            int count = 0, total = 0;
            for (int j = 0; j < 9; j++) {
                ItemStack item = unit.getItem(j);
                if (used[j] || !item.isEmpty() && !ItemStack.isSameItemSameComponents(source,item)
                        || !accepts(level,j,source)) continue;
                slots[count++] = j;
                total += item.getCount();
                used[j] = true;
            }
            if (count == 0 || total > source.getMaxStackSize()*count) continue;
            for (int j = 0; j < count; j++) {
                int amount = Math.ceilDiv(total,count-j);
                total -= amount;
                if (amount != unit.getItem(slots[j]).getCount())
                    unit.setItem(slots[j],amount == 0 ? ItemStack.EMPTY : source.copyWithCount(amount));
            }
        }
        for (int i = 0; i < 9; i++) balanced[i] = unit.getItem(i).copy();
    }

    private record Work(CraftingInput.Positioned actual, ItemStack output) {}

    private Work assemble(ServerLevel level) {
        if (recipe == null) return null;
        var real = new ArrayList<ItemStack>(9);
        for (int slot = 0; slot < 9; slot++) {
            if (unit.samples.getItem(slot).isEmpty()) {
                real.add(ItemStack.EMPTY);
                continue;
            }
            var actual = unit.getItem(slot);
            if (actual.isEmpty() || !accepts(level,slot,actual)) return null;
            real.add(actual.copyWithCount(1));
        }
        var positioned = CraftingInput.ofPositioned(3,3,real);
        if (positioned.input().isEmpty() || !recipe.value().matches(positioned.input(),level)) return null;
        var output = recipe.value().assemble(positioned.input());
        if (output.isEmpty() || output.getCount() > output.getMaxStackSize()) return null;
        var present = unit.getItem(18);
        if (!present.isEmpty() && (!ItemStack.isSameItemSameComponents(present,output)
                || present.getCount() + output.getCount() > present.getMaxStackSize())) return null;
        return new Work(positioned,output.copy());
    }

    boolean tick(ServerLevel level) {
        balance(level);
        if (recipe == null || unit.eu < unit.rates.cost()) return false;
        Work current = assemble(level);
        if (current == null) return false;
        unit.eu -= unit.rates.cost();
        if (++unit.progress >= unit.rates.duration()) {
            unit.progress = 0;
            for (int i = 0; i < unit.rates.operations(); i++) {
                if (i != 0) current = assemble(level);
                if (current == null) break;
                commit(level,current);
            }
        }
        return true;
    }

    private void commit(ServerLevel level, Work work) {
        var grid = work.actual();
        var leftovers = recipe.value().getRemainingItems(grid.input());
        for (int i = 0; i < 9; i++) if (!unit.samples.getItem(i).isEmpty()) unit.removeItem(i,1);
        unit.store(18,work.output());
        for (int i = 0; i < leftovers.size(); i++) {
            ItemStack remaining = leftovers.get(i).copy();
            if (remaining.isEmpty()) continue;
            // CraftingInput trims empty borders. A reusable tool goes back to its actual column.
            if (i < grid.input().size()) {
                int slot = grid.left() + i % grid.input().width() + 3*(grid.top()+i/grid.input().width());
                if (accepts(level,slot,remaining)) merge(slot,remaining);
            }
            for (boolean empty : new boolean[]{false,true}) {
                for (int j = 9; j < 18 && !remaining.isEmpty(); j++)
                    if (unit.getItem(j).isEmpty() == empty) merge(j,remaining);
            }
            if (!remaining.isEmpty()) {
                var pos = unit.getBlockPos();
                Containers.dropItemStack(level,pos.getX(),pos.getY(),pos.getZ(),remaining);
            }
        }
    }

    private void merge(int slot, ItemStack remainder) {
        var existing = unit.getItem(slot);
        if (!existing.isEmpty() && !ItemStack.isSameItemSameComponents(existing,remainder)) return;
        int amount = Math.min(remainder.getCount(),remainder.getMaxStackSize()-existing.getCount());
        if (amount > 0) unit.store(slot,remainder.split(amount));
    }
}
