package ic2.port.neoforge.items;

import ic2.port.transport.ItemNeighbors;
import java.util.LinkedHashSet;
import java.util.function.IntPredicate;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

public record NeoItems(ResourceHandler<ItemResource> storage) implements ItemNeighbors.Storage {
    public static void register() {
        ItemNeighbors.register((level, pos, side) -> {
            if (Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return null;
            var storage = Capabilities.Item.BLOCK.getCapability(level, pos, null, null, side);
            return storage == null ? null : new NeoItems(storage);
        });
    }

    @Override public Iterable<ItemStack> offers() {
        var types = new LinkedHashSet<ItemResource>();
        for (int slot = 0; slot < storage.size(); slot++) {
            var type = storage.getResource(slot);
            if (!type.isEmpty() && storage.getAmountAsLong(slot) > 0) types.add(type);
        }
        return types.stream().map(ItemResource::toStack).toList();
    }

    @Override public int transfer(boolean extract, ItemStack stack, int limit, IntPredicate accept) {
        if (Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return 0;
        try (var tx = Transaction.openRoot()) {
            var type = ItemResource.of(stack);
            int moved = extract ? storage.extract(type, limit, tx) : storage.insert(type, limit, tx);
            if (moved <= 0 || moved > limit || !accept.test(moved)) return 0;
            tx.commit();
            return moved;
        }
    }
}
