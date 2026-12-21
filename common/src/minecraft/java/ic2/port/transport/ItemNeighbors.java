package ic2.port.transport;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

/** Resolve the actual touching face. Never try a second API to evade a container's slot rules. */
public final class ItemNeighbors {
    public interface Provider {
        Storage find(ServerLevel level, BlockPos pos, Direction side);
    }

    public interface Storage {
        /** Unique nonempty item types, including their components, in the supplier's order. */
        Iterable<ItemStack> offers();

        /** Commit only if the local inventory accepts the exact staged amount. */
        int transfer(boolean extract, ItemStack type, int limit, IntPredicate accept);
    }

    private static Provider provider = (level, pos, side) -> null;
    public static void register(Provider lookup) { provider = lookup; }

    private static boolean loaded(ServerLevel level, BlockPos pos) {
        return level.isInWorldBounds(pos)
                && level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    // StackUtil.getAdjacentInventories on Forge 1.12 sorts ordinary neighbours in
    // reverse EnumFacing order. See the six-dispenser recording in tools/legacy/upgrades.tsv.
    private static final List<Direction> ORDER = List.of(Direction.EAST, Direction.WEST, Direction.SOUTH,
            Direction.NORTH, Direction.UP, Direction.DOWN);

    public static List<Direction> order(ServerLevel level, BlockPos from) {
        List<Direction> personal = null;
        for (var side : ORDER) {
            var pos = from.relative(side);
            if (!loaded(level, pos) || !(level.getBlockEntity(pos) instanceof ic2.port.devices.DeviceEntity tile)) continue;
            String id = BuiltInRegistries.BLOCK.getKey(tile.getBlockState().getBlock()).getPath();
            // The original IPersonalBlock group came first. Sided permissions still apply.
            if (id.equals("trade_o_mat") || id.equals("energy_o_mat") || id.equals("personal_chest")) {
                if (personal == null) personal = new ArrayList<>(6);
                personal.add(side);
            }
        }
        if (personal == null) return ORDER;
        for (var side : ORDER) if (!personal.contains(side)) personal.add(side);
        return personal;
    }

    private static Container container(ServerLevel level, BlockPos pos) {
        var entity = level.getBlockEntity(pos);
        if (entity instanceof ic2.port.reactor.ReactorAccessEntity access) return access.inventory();
        if (!(entity instanceof Container other)) return null;
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof ChestBlock chest) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE)
            return other;
        if (!loaded(level, ChestBlock.getConnectedBlockPos(pos, state))) return null;
        // Like a hopper we can work under a lid, but never expose a partially loaded double chest.
        var pair = ChestBlock.getContainer(chest, state, level, pos, true);
        return pair instanceof CompoundContainer ? pair : null;
    }

    private record Link(ServerLevel level, BlockPos from, BlockEntity owner, BlockPos to, BlockEntity target,
                        BlockState state, Storage storage, int module, ItemStack installed) {
        boolean valid() {
            return loaded(level, from) && loaded(level, to) && level.getBlockEntity(from) == owner
                    && level.getBlockState(to) == state && level.getBlockEntity(to) == target
                    && (module < 0 || owner instanceof Container slots && ItemStack.matches(installed, slots.getItem(module)));
        }
    }

    private static Link external(ServerLevel level, BlockPos from, BlockPos to, Direction side, int module) {
        var target = level.getBlockEntity(to);
        if (target instanceof Container || target instanceof ic2.port.reactor.ReactorAccessEntity) return null;
        var state = level.getBlockState(to);
        if (state.isAir()) return null;
        var owner = level.getBlockEntity(from);
        // A native handler can invoke other mods while a transfer is being staged.
        // Refuse the transfer if either block or its installed filter has since changed.
        var installed = module >= 0 && owner instanceof Container slots ? slots.getItem(module).copy() : ItemStack.EMPTY;
        var storage = provider.find(level, to, side);
        return storage == null ? null : new Link(level, from, owner, to, target, state, storage, module, installed);
    }

    public static boolean connected(ServerLevel level, BlockPos from, Direction side) {
        var pos = from.relative(side);
        if (!loaded(level, pos)) return false;
        var inventory = container(level, pos);
        if (inventory instanceof WorldlyContainer sided) return sided.getSlotsForFace(side.getOpposite()).length > 0;
        return inventory != null || external(level, from, pos, side.getOpposite(), -1) != null;
    }

    public static int dispatch(ServerLevel level, BlockPos pos, Direction side, Container source, int slot,
                               int amount, boolean complete) {
        var to = pos.relative(side);
        if (source instanceof BlockEntity tile && (tile.isRemoved() || level.getBlockEntity(pos) != tile)) return 0;
        if (!loaded(level, to) || amount <= 0 || slot < 0 || slot >= source.getContainerSize()) return 0;
        var sink = container(level, to);
        if (sink != null) return Upgrades.dispatch(source, slot, sink, side.getOpposite(), amount, complete);
        var link = external(level, pos, to, side.getOpposite(), -1);
        return link == null ? 0 : push(link, source, slot, amount, complete, null);
    }

    static void operate(ServerLevel level, BlockPos pos, Direction side, WorldlyContainer owner,
                        int module, int amount, Predicate<ItemStack> filter, boolean pull) {
        var to = pos.relative(side);
        if (!loaded(level, to)) return;
        var other = container(level, to);
        if (owner == other) return;
        if (other != null) {
            if (pull) Upgrades.transfer(other, side.getOpposite(), owner, side, amount, filter);
            else Upgrades.transfer(owner, side, other, side.getOpposite(), amount, filter);
            return;
        }
        var link = external(level, pos, to, side.getOpposite(), module);
        if (link == null || !link.valid()) return;
        int[] slots = owner.getSlotsForFace(side);
        if (pull) {
            for (var stack : link.storage.offers()) {
                if (stack.isEmpty() || filter != null && !filter.test(stack)) continue;
                for (int slot : slots) {
                    if (slot < 0 || slot >= owner.getContainerSize()) continue;
                    amount -= pull(link, owner, side, slot, stack, amount);
                    if (amount == 0 || !link.valid()) return;
                }
            }
        } else for (int slot : slots) {
            if (slot < 0 || slot >= owner.getContainerSize()) continue;
            var item = owner.getItem(slot);
            if (item.isEmpty() || filter != null && !filter.test(item)
                    || !owner.canTakeItemThroughFace(slot, item, side)) continue;
            amount -= push(link, owner, slot, Math.min(item.getCount(), amount), false, side);
            if (amount == 0 || !link.valid()) return;
        }
    }

    private static int push(Link link, Container owner, int slot, int amount, boolean complete, Direction face) {
        var before = owner.getItem(slot).copy();
        if (before.isEmpty() || before.getCount() < amount || !link.valid()) return 0;
        int moved = link.storage.transfer(false, before, amount, sent -> {
            if (sent <= 0 || sent > amount || complete && sent != amount || !link.valid()
                    || !ItemStack.matches(before, owner.getItem(slot))
                    || face != null && owner instanceof WorldlyContainer sided
                    && !sided.canTakeItemThroughFace(slot, before, face)) return false;
            var removed = owner.removeItem(slot, sent);
            if (ItemStack.matches(removed, before.copyWithCount(sent))
                    && ItemStack.matches(owner.getItem(slot), before.copyWithCount(before.getCount() - sent))) return true;
            owner.setItem(slot, before);
            return false;
        });
        if (moved > 0) owner.setChanged();
        return moved;
    }

    private static int pull(Link link, WorldlyContainer owner, Direction face, int slot, ItemStack type, int limit) {
        var before = owner.getItem(slot).copy();
        if (!before.isEmpty() && !ItemStack.isSameItemSameComponents(before, type)
                || !Upgrades.accepts(owner, slot, type, face)) return 0;
        int room = Math.min(type.getMaxStackSize(), owner.getMaxStackSize(type)) - before.getCount();
        int amount = Math.min(room, limit);
        if (amount <= 0 || !link.valid()) return 0;
        int moved = link.storage.transfer(true, type, amount, received -> {
            if (received <= 0 || received > amount || !link.valid() || !ItemStack.matches(before, owner.getItem(slot))
                    || !Upgrades.accepts(owner, slot, type, face)) return false;
            var result = type.copyWithCount(before.getCount() + received);
            owner.setItem(slot, result.copy());
            if (ItemStack.matches(result, owner.getItem(slot))) return true;
            owner.setItem(slot, before);
            return false;
        });
        if (moved > 0) owner.setChanged();
        return moved;
    }

    private ItemNeighbors() {}
}
