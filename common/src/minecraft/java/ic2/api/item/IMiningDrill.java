package ic2.api.item;

import ic2.port.energy.EnergizedItem;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Implement on an Item to make it usable in the IC2 Miner. Ordinary harvest rules
 * (including Item.isCorrectToolForDrops) still apply. Implement ElectricDevice as
 * well to let the Miner recharge a non-stackable drill at up to tier 3.
 *
 * The miner calls these methods on the server. Do not change the world or inventory
 * here. The miner owns block replacement, loot, pipe placement and lifting costs.
 */
public interface IMiningDrill {
    /** Whole EU per work tick, non-negative. This query must be side-effect free. */
    int energyUse(ItemStack stack, Level world, BlockPos pos, BlockState state);

    /** Number of work ticks, non-negative. This query must be side-effect free. */
    int breakTime(ItemStack stack, Level world, BlockPos pos, BlockState state);

    /**
     * Apply the drill's cost to the supplied working copy. The Miner commits it
     * only if this returns true and the target is successfully replaced.
     */
    boolean breakBlock(ItemStack stack, Level world, BlockPos pos, BlockState state);

    /** The port stores whole EU, so a fractional debit rounds up. */
    default boolean tryUsePower(ItemStack drill, double amount) {
        return amount >= 0 && amount <= Integer.MAX_VALUE
                && (amount == 0 || EnergizedItem.consume(drill, (int)Math.ceil(amount)));
    }
}
