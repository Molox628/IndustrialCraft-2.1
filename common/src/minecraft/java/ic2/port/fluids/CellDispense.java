package ic2.port.fluids;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DispenseBehavior;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DispenserBlock;

/** Forge DispenseFluidContainer targets fluid blocks, not tanks. Leave failures to the
 * ordinary dispenser chain so it ejects exactly one unmodified cell. */
public enum CellDispense implements DispenseBehavior {
    INSTANCE;

    private static final MapCodec<CellDispense> CODEC = MapCodec.unit(INSTANCE);

    @Override public DispenseResult execute(BlockSource source, ItemStack stack) {
        var pos = source.pos().relative(source.state().getValue(DispenserBlock.FACING));
        var result = WorldCells.transfer(source.level(), pos, stack);
        return result.isEmpty() ? DispenseResult.failure() : DispenseBehavior.consumeWithRemainder(source, stack, result);
    }
    @Override public MapCodec<CellDispense> codec() { return CODEC; }
}
