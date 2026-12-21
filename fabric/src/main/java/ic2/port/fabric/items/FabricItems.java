package ic2.port.fabric.items;

import ic2.port.transport.ItemNeighbors;
import java.util.LinkedHashSet;
import java.util.function.IntPredicate;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.world.item.ItemStack;

public record FabricItems(Storage<ItemVariant> storage) implements ItemNeighbors.Storage {
    public static void register() {
        ItemNeighbors.register((level, pos, side) -> {
            if (Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return null;
            var storage = ItemStorage.SIDED.find(level, pos, side);
            return storage == null ? null : new FabricItems(storage);
        });
    }

    @Override public Iterable<ItemStack> offers() {
        var types = new LinkedHashSet<ItemVariant>();
        for (var view : storage.nonEmptyViews()) types.add(view.getResource());
        return types.stream().map(ItemVariant::toStack).toList();
    }

    @Override public int transfer(boolean extract, ItemStack stack, int limit, IntPredicate accept) {
        if (Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return 0;
        try (var tx = Transaction.openOuter()) {
            var type = ItemVariant.of(stack);
            long moved = extract ? storage.extract(type, limit, tx) : storage.insert(type, limit, tx);
            if (moved <= 0 || moved > limit || !accept.test((int) moved)) return 0;
            tx.commit();
            return (int) moved;
        }
    }
}
