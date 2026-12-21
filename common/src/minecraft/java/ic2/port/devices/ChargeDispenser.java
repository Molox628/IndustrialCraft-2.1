package ic2.port.devices;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DispenseBehavior;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.phys.Vec3;

/** An obstructed dispenser keeps its charge. It must never delete a neighbor's block or inventory. */
public enum ChargeDispenser implements DispenseBehavior {
    INSTANCE;

    private static final MapCodec<ChargeDispenser> CODEC = MapCodec.unit(INSTANCE);

    @Override public DispenseResult execute(BlockSource source,ItemStack stack) {
        var pos=source.pos().relative(source.state().getValue(DispenserBlock.FACING));
        var level=source.level();
        if (!level.isInWorldBounds(pos) || !level.hasChunkAt(pos) || !level.isEmptyBlock(pos))
            return DispenseResult.stoppingFailure();
        var entity=PrimedCharge.create(level,Vec3.atBottomCenterOf(pos),false,5.5f,0,null,false,0);
        if(!level.addFreshEntity(entity)) return DispenseResult.stoppingFailure();
        IndustrialCharge.sound(level,entity);
        stack.shrink(1);
        return DispenseResult.success(stack);
    }
    @Override public MapCodec<ChargeDispenser> codec() { return CODEC; }
}
