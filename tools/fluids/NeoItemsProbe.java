package ic2test.cells;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

final class NeoItemsProbe {
    private static final ItemStacksResourceHandler BOX = new ItemStacksResourceHandler(1) {
        @Override protected int getCapacity(int slot, ItemResource type) { return 5; }
        @Override public int insert(int slot, ItemResource type, int maximum, TransactionContext tx) {
            int count = super.insert(slot, type, maximum, tx);
            if (count > 0) AdvancedProbe.staged();
            return count;
        }
        @Override public int extract(int slot, ItemResource type, int maximum, TransactionContext tx) {
            int count = super.extract(slot, type, maximum, tx);
            if (count > 0) AdvancedProbe.staged();
            return count;
        }
    };
    static void install(RegisterCapabilitiesEvent event) {
        event.registerBlock(Capabilities.Item.BLOCK, (level, pos, state, tile, side) ->
                AdvancedProbe.TARGET.equals(pos) && side == Direction.WEST ? BOX : null, AdvancedProbe.FOREIGN);
    }
    static void verify(ServerLevel level) {
        AdvancedProbe.nativeStorage(level, () -> BOX.getResource(0).toStack(BOX.getAmountAsInt(0)), operation -> {
            try (var tx = Transaction.openRoot()) { operation.run(); }
        });
    }
}
