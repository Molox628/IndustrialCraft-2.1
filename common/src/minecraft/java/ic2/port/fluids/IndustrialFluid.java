package ic2.port.fluids;

import dev.architectury.core.fluid.ArchitecturyFlowingFluid;
import dev.architectury.core.fluid.ArchitecturyFluidAttributes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;

import static net.minecraft.world.effect.MobEffects.*;

final class IndustrialFluid extends ArchitecturyFlowingFluid {
    final FluidKind kind;
    private final ClassicFlow flow;

    IndustrialFluid(FluidKind kind, ArchitecturyFluidAttributes properties) {
        super(properties);
        this.kind = kind;
        flow = new ClassicFlow(this);
    }

    @Override public Vec3 getFlow(BlockGetter level, BlockPos pos, FluidState state) {
        return flow.vector(level, pos);
    }

    @Override public double getFlowScale(Level level) {
        // Rising gas has a texture direction but never accelerates entities.
        return kind.rises() ? 0 : Fluids.WATER.getFlowScale(level);
    }

    @Override protected boolean canBeReplacedWith(FluidState state, BlockGetter level, BlockPos pos,
                                                  FluidState incoming, Direction direction) {
        return ClassicFlow.displaces(incoming.getType(), this);
    }

    @Override public void tick(ServerLevel level, BlockPos pos, BlockState state, FluidState fluid) {
        if (!(state.getBlock() instanceof IndustrialLiquid)) return;
        flow.tick(level, pos, state);
        if (!level.getFluidState(pos).is(this)) return;
        if (kind == FluidKind.PAHOEHOE_LAVA) {
            if (fluid.isSource() && level.getMaxLocalRawBrightness(pos) >= level.getRandom().nextInt(120)) {
                level.setBlockAndUpdate(pos, FluidContent.basalt.get().defaultBlockState());
                return;
            }
            if (((IndustrialLiquid) state.getBlock()).harden(level, pos, state)) return;
        } else if (kind == FluidKind.HOT_WATER) {
            if (fluid.isSource() && !level.getFluidState(pos.below(2)).is(Fluids.LAVA)
                    && !level.getFluidState(pos.below()).is(this) && level.getRandom().nextInt(60) == 0) {
                level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
                return;
            }
        } else return;
        level.scheduleTick(pos, this, getTickDelay(level));
    }

    @Override protected void entityInside(Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects) {
        contact(level, entity);
    }

    void contact(Level level, Entity entity) {
        if (level.isClientSide()) return;
        if (kind == FluidKind.PAHOEHOE_LAVA) entity.igniteForSeconds(10);
        if (kind == FluidKind.HOT_COOLANT) entity.igniteForSeconds(30);
        if (!(entity instanceof LivingEntity living)) return;
        switch (kind) {
            case CONSTRUCTION_FOAM -> effect(living, SLOWNESS, 300, 2);
            case UU_MATTER -> effect(living, REGENERATION, 100, 1);
            case STEAM, SUPERHEATED_STEAM -> effect(living, BLINDNESS, 300, 0);
            case HOT_WATER -> effect(living, living.typeHolder().is(EntityTypeTags.UNDEAD) ? WITHER : REGENERATION,
                    100, level.getRandom().nextInt(2));
            default -> {}
        }
    }

    private static void effect(LivingEntity entity, Holder<MobEffect> effect, int duration, int strength) {
        if (!entity.hasEffect(effect)) entity.addEffect(new MobEffectInstance(effect, duration, strength, true, true));
    }
}
