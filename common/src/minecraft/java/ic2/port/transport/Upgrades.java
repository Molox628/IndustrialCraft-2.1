package ic2.port.transport;

import java.util.function.Predicate;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Owner upgrades access the owner's machine IO. Neighbours always see the actual connecting face. */
public final class Upgrades {
    static int direction(ItemStack upgrade) {
        var data = upgrade.get(DataComponents.CUSTOM_DATA);
        return data == null ? 0 : data.copyTag().getIntOr("dir", 0);
    }

    public static boolean allows(ItemStack upgrade, Direction side) {
        return allows(direction(upgrade), side);
    }

    private static boolean allows(int dir, Direction side) {
        return dir == 0 || dir == side.get3DDataValue() + 1;
    }

    public static boolean isItemModule(ItemStack stack) {
        return stack.getItem() instanceof UpgradeItem module && !module.fluid;
    }

    public static boolean isItemPuller(ItemStack stack) {
        return stack.getItem() instanceof UpgradeItem module && !module.fluid && module.pull;
    }

    public static void operate(Level level, BlockPos pos, WorldlyContainer owner, int index) {
        var stack = owner.getItem(index);
        if (!(level instanceof ServerLevel server) || stack.isEmpty() || !(stack.getItem() instanceof UpgradeItem module)
                || module.fluid) return;
        var filter = module.advanced ? UpgradeFilter.get(stack, level.registryAccess()) : null;
        if (filter != null && !filter.valid) return;
        int count = stack.getCount();
        var settings = stack.get(DataComponents.CUSTOM_DATA);
        int amount = UpgradeRules.perNeighbor(count);
        int dir = direction(stack);
        if (dir < 0 || dir > 6) return;
        var sides = dir == 0 ? ItemNeighbors.order(server, pos) : java.util.List.of(Direction.from3DDataValue(dir - 1));
        for (Direction side : sides) {
            if (owner instanceof BlockEntity tile
                    && (tile.isRemoved() || level.getBlockEntity(pos) != tile)) break;
            if (owner.getItem(index) != stack || stack.getCount() != count
                    || stack.get(DataComponents.CUSTOM_DATA) != settings) break;
            ItemNeighbors.operate(server, pos, side, owner, index, amount, filter, module.pull);
        }
    }

    private static int[] accessible(Container inventory, Direction side) {
        return inventory instanceof WorldlyContainer sided ? sided.getSlotsForFace(side)
                : IntStream.range(0, inventory.getContainerSize()).toArray();
    }

    static boolean accepts(Container target, int slot, ItemStack stack, Direction side) {
        return target.canPlaceItem(slot, stack) && (!(target instanceof WorldlyContainer sided)
                || sided.canPlaceItemThroughFace(slot, stack, side));
    }

    static void transfer(Container source, Direction from, Container sink, Direction to,
                                 int remaining, Predicate<ItemStack> filter) {
        int[] targets = accessible(sink, to);
        if (targets.length == 0) return;
        for (int slot : accessible(source, from)) {
            if (slot < 0 || slot >= source.getContainerSize()) continue;
            ItemStack stack = source.getItem(slot);
            if (stack.isEmpty() || filter != null && !filter.test(stack)) continue;
            for (int dest : targets) {
                if (dest < 0 || dest >= sink.getContainerSize()) continue;
                ItemStack item = source.getItem(slot);
                if (item.isEmpty() || !ItemStack.isSameItemSameComponents(item, stack)
                        || !source.canTakeItem(sink, slot, item) || source instanceof WorldlyContainer sided
                        && !sided.canTakeItemThroughFace(slot, item, from)) break;
                ItemStack old = sink.getItem(dest);
                if (!old.isEmpty() && !ItemStack.isSameItemSameComponents(item, old)) continue;
                if (!accepts(sink, dest, item, to)) continue;
                int room = Math.min(item.getMaxStackSize(), sink.getMaxStackSize(item)) - old.getCount();
                int send = Math.min(room, Math.min(remaining, item.getCount()));
                if (send <= 0) continue;
                int moved = move(source, slot, sink, dest, send, to);
                if (moved == 0) break;
                remaining -= moved;
                if (remaining == 0) return;
            }
        }
    }

    /** Active push by an inventory owner. Simulate the entire filter batch before debiting any stock. */
    public static int dispatch(Container source, int slot, Container target, Direction input, int amount,
                               boolean complete) {
        if (source == target || amount <= 0 || slot < 0 || slot >= source.getContainerSize()) return 0;
        var item = source.getItem(slot).copy();
        if (item.isEmpty() || item.getCount() < amount) return 0;
        int[] slots = IntStream.of(accessible(target,input)).distinct().toArray();
        int[] reserved = new int[slots.length];
        int remaining = amount;
        for (int i = 0; i < slots.length && remaining > 0; i++) {
            int dest = slots[i];
            if (dest < 0 || dest >= target.getContainerSize() || !accepts(target,dest,item,input)) continue;
            var existing = target.getItem(dest);
            if (!existing.isEmpty() && !ItemStack.isSameItemSameComponents(existing,item)) continue;
            int room = Math.min(item.getMaxStackSize(),target.getMaxStackSize(item)) - existing.getCount();
            if (room <= 0) continue;
            reserved[i] = Math.min(room,remaining);
            remaining -= reserved[i];
        }
        if (complete && remaining > 0) return 0;
        int moved = 0;
        for (int i = 0; i < slots.length; i++) {
            if (reserved[i] == 0) continue;
            if (!ItemStack.isSameItemSameComponents(source.getItem(slot),item)) break;
            int sent = move(source,slot,target,slots[i],reserved[i],input);
            moved += sent;
            if (reserved[i] > sent) break;
        }
        return moved;
    }

    public static boolean sortingMatch(ItemStack stack, ItemStack filter) {
        return UpgradeFilter.sortingMatch(stack,filter);
    }

    /** Debit first. Inventories can refuse extraction or cap an insertion below their declared limit. */
    private static int move(Container source, int slot, Container sink, int dest, int send, Direction side) {
        ItemStack before = source.getItem(slot).copy();
        ItemStack target = sink.getItem(dest).copy();
        ItemStack taken = source.removeItem(slot, send);
        int removed = before.getCount() - source.getItem(slot).getCount();
        if (removed <= 0) return 0;
        int credited = 0;
        if (removed == taken.getCount() && removed <= send && ItemStack.isSameItemSameComponents(before, taken)
                && ItemStack.matches(target, sink.getItem(dest)) && accepts(sink, dest, taken, side)) {
            sink.setItem(dest, taken.copyWithCount(target.getCount() + removed));
            ItemStack result = sink.getItem(dest);
            if (ItemStack.isSameItemSameComponents(result, before))
                credited = Math.clamp(result.getCount() - target.getCount(), 0, removed);
        }
        if (credited < removed) source.setItem(slot, before.copyWithCount(before.getCount() - credited));
        source.setChanged();
        if (credited > 0) sink.setChanged();
        return credited;
    }

    private Upgrades() {}
}
