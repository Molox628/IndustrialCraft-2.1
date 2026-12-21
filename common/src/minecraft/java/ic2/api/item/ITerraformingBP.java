package ic2.api.item;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Implement on an Item to supply an IC2 terraformer blueprint. Calls are made on the server.
 * Inspection receives a copy. The operation receives the installed stack so the item can wear out. */
public interface ITerraformingBP {
    /** Finite nonnegative EU cost. A failed operation consumes one tenth. */
    double getConsume(ItemStack stack);
    /** Search range in blocks, normally a multiple of five. */
    int getRange(ItemStack stack);
    /** Called when a player installs a blueprint. As in IC2, automation uses the slot's type filter. */
    boolean canInsert(ItemStack stack, Player player, Level world, BlockPos pos);
    /** The target starts at the height of the machine. Do not force or load additional chunks. */
    boolean terraform(ItemStack stack, Level world, BlockPos pos);
}
