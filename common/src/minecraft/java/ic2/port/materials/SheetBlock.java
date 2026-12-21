package ic2.port.materials;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.*;

final class SheetBlock extends Block {
    private static final VoxelShape SHAPE = Block.box(0,0,0,16,2,16);
    private final boolean resin, rubber;
    SheetBlock(Properties settings, String name) {
        super(settings.strength(name.equals("resin_sheet") ? 1.6f : .8f,
                name.equals("resin_sheet") ? .5f : name.equals("rubber_sheet") ? 2f : .8f));
        resin = name.equals("resin_sheet");
        rubber = name.equals("rubber_sheet");
    }
    private static boolean solid(LevelReader level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getBlockState(pos).isRedstoneConductor(level,pos);
    }
    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        if (!resin && !rubber || solid(level,pos.below())) return true;
        if (rubber) for (var side:Direction.Plane.HORIZONTAL) {
            var neighbor=pos.relative(side);
            if (solid(level,neighbor) || level.hasChunkAt(neighbor) && level.getBlockState(neighbor).is(this)) return true;
        }
        return false;
    }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,
            BlockPos pos,Direction side,BlockPos neighbor,BlockState other,RandomSource random) {
        return canSurvive(state,level,pos) ? state : Blocks.AIR.defaultBlockState();
    }
    private boolean anchored(LevelReader world,BlockPos pos,Direction side) {
        for (int i=1;i<=16;i++) {
            var next=pos.relative(side,i);
            if (solid(world,next)) return true;
            if (!world.hasChunkAt(next) || !world.getBlockState(next).is(this)) break;
            if (solid(world,next.below())) return true;
        }
        return false;
    }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) {
        return SHAPE;
    }
    @Override protected VoxelShape getCollisionShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) {
        if (resin || !rubber && context instanceof EntityCollisionContext c && c.getEntity() instanceof Player p
                && (p.isShiftKeyDown() || p.getY()<pos.getY()+.125-p.maxUpStep())) return Shapes.empty();
        return SHAPE;
    }
    @Override protected void entityInside(BlockState state,Level level,BlockPos pos,Entity e,InsideBlockEffectApplier effects,boolean movement) {
        if (resin) {
            e.fallDistance *= .75;
            e.setDeltaMovement(e.getDeltaMovement().multiply(.6,.85,.6));
        } else if (!rubber) e.fallDistance *= .95;
    }
    @Override public void fallOn(Level level,BlockState state,BlockPos pos,Entity entity,double distance) {
        if (rubber && !solid(level,pos.below())) {
            if (entity instanceof LivingEntity &&
                    !(anchored(level,pos,Direction.NORTH) && anchored(level,pos,Direction.SOUTH)) &&
                    !(anchored(level,pos,Direction.WEST) && anchored(level,pos,Direction.EAST))) {
                if (!level.isClientSide()) level.removeBlock(pos,false);
            } else if (entity.getDeltaMovement().y <= -.4) {
                double factor = entity instanceof ServerPlayer p && p.getLastClientInput().jump() ? 1.3 :
                        entity instanceof Player && entity.isShiftKeyDown() ? .1 : .8;
                entity.resetFallDistance();
                entity.setDeltaMovement(entity.getDeltaMovement().multiply(1.1,-factor,1.1));
                entity.syncVelocity=true;
                return;
            }
        }
        super.fallOn(level,state,pos,entity,distance);
    }
}
