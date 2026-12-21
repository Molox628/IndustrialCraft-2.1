package ic2test.cells;

import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleItemStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

final class FabricItemsProbe {
    private static final SingleItemStorage BOX = new SingleItemStorage() {
        @Override protected long getCapacity(ItemVariant type) { return 5; }
        @Override public long insert(ItemVariant type, long maximum, TransactionContext tx) {
            long count = super.insert(type, maximum, tx);
            if (count > 0) AdvancedProbe.staged();
            return count;
        }
        @Override public long extract(ItemVariant type, long maximum, TransactionContext tx) {
            long count = super.extract(type, maximum, tx);
            if (count > 0) AdvancedProbe.staged();
            return count;
        }
    };
    static void install() {
        ItemStorage.SIDED.registerForBlocks((level, pos, state, tile, side) ->
                AdvancedProbe.TARGET.equals(pos) && side == Direction.WEST ? BOX : null, AdvancedProbe.FOREIGN);
    }
    static void verify(ServerLevel level) {
        AdvancedProbe.nativeStorage(level, () -> BOX.variant.toStack((int)BOX.amount), operation -> {
            try (var tx = Transaction.openOuter()) { operation.run(); }
        });
    }
}
