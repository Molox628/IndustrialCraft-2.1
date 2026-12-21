package ic2.port.fluids;

import dev.architectury.event.EventResult;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Manual cell exchange. A native tank and the hand commit the same integral mB amount. */
public final class ExternalCells {
    @FunctionalInterface public interface Lookup {
        Tank find(Level level, BlockPos pos, Direction side);
    }

    @FunctionalInterface public interface Tank {
        /** Return the replacement stack after a successful transaction, otherwise return null. */
        ItemStack transfer(ItemStack input, boolean pour, Predicate<ItemStack> ready);
    }

    private record Click(ResourceKey<Level> dimension, BlockPos pos, long tick) {}
    private static final Map<Player, Click> LAST = new WeakHashMap<>();
    private static Lookup lookup;

    public static void register(Lookup backend) { lookup = backend; }

    static EventResult use(Player player, InteractionHand hand, BlockPos pos, Direction side, BlockEntity target) {
        if (lookup == null || target == null || target.isRemoved()) return EventResult.pass();
        var initial = player.getItemInHand(hand);
        if (initial.getCount() > initial.getMaxStackSize()) return EventResult.interruptFalse();
        var level = player.level();
        var tank = lookup.find(level, pos, side);
        if (tank == null) return EventResult.pass();
        if (level.isClientSide()) return EventResult.interruptTrue();
        if (!accessible(player, target)) return EventResult.interruptFalse();

        // A duplicate use packet must not immediately reverse the transaction with the replacement cell.
        var click = new Click(level.dimension(), pos.immutable(), level.getGameTime());
        var previous = LAST.put(player, click);
        if (click.equals(previous)) return EventResult.interruptFalse();
        int moved = 0;
        try {
            boolean empty = WorldCells.key(initial).equals("ic2:fluid_cell");
            int count = empty || player.hasInfiniteMaterials() ? 1 : initial.getCount();
            for (int i = 0; i < count; i++) {
                var cell = player.getItemInHand(hand);
                if (cell.isEmpty() || cell != initial) break;
                if (i > 0) {
                    tank = lookup.find(level, pos, side);
                    if (tank == null) break;
                }
                var snapshot = cell.copy();
                ItemStack result = tank.transfer(snapshot, player.isShiftKeyDown(), output ->
                        player.level() == level && WorldCells.mayUse(player, pos, side, cell)
                        && level.getBlockEntity(pos) == target && !target.isRemoved() && accessible(player, target)
                        && player.getItemInHand(hand) == cell && ItemStack.matches(cell, snapshot)
                        && room(player, cell, output));
                if (result == null) break;
                // No mutation of the hand or inventory during lookup, simulation, or an aborted transaction.
                WorldCells.exchange(player, hand, result);
                moved++;
            }
            if (moved == 0) return EventResult.interruptFalse();
            player.containerMenu.broadcastChanges();
            return EventResult.interruptTrue();
        } finally {
            if (moved == 0) {
                if (previous == null) LAST.remove(player);
                else LAST.put(player, previous);
            }
        }
    }

    private static boolean accessible(Player player, BlockEntity target) {
        return !(target instanceof BaseContainerBlockEntity inventory) || inventory.canOpen(player);
    }

    static boolean room(Player player, ItemStack source, ItemStack result) {
        if (!player.hasInfiniteMaterials() && source.getCount() == 1) return true;
        var inventory = player.getInventory();
        if (player.hasInfiniteMaterials() && (WorldCells.key(result).equals("ic2:fluid_cell")
                || inventory.contains(result))) return true;
        return inventory.getFreeSlot() >= 0 || inventory.getSlotWithRemainingSpace(result) >= 0;
    }

    private ExternalCells() {}
}
