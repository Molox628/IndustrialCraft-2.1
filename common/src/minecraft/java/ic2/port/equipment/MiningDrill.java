package ic2.port.equipment;

import ic2.api.item.IMiningDrill;
import ic2.port.mining.Mining.Job;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** The hand tool and automatic Miner use the same drill, with the legacy machine-specific costs. */
public final class MiningDrill extends ElectricTool implements IMiningDrill {
    private final Job job;

    MiningDrill(Properties properties, Gear gear) {
        super(properties, gear);
        job = Job.drill("ic2:" + gear.id());
        if (job == Job.NONE) throw new IllegalArgumentException("Not a drill: " + gear);
    }

    @Override public int energyUse(ItemStack stack, Level world, BlockPos pos, BlockState state) { return job.rate; }
    @Override public int breakTime(ItemStack stack, Level world, BlockPos pos, BlockState state) { return job.ticks; }
    @Override public boolean breakBlock(ItemStack stack, Level world, BlockPos pos, BlockState state) {
        return tryUsePower(stack, job.tool);
    }
}
