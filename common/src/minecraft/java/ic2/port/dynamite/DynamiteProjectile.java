package ic2.port.dynamite;

import ic2.port.explosion.Explosions;
import ic2.port.fluids.FluidContent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class DynamiteProjectile extends Projectile implements ItemSupplier {
    private final boolean sticky;
    private int fuse = Dynamite.THROWN, groundTicks;
    private BlockPos anchor;

    DynamiteProjectile(EntityType<? extends DynamiteProjectile> type, Level level, boolean sticky) {
        super(type, level);
        this.sticky = sticky;
    }

    DynamiteProjectile(Level level, boolean sticky, Vec3 start, LivingEntity owner, int fuse) {
        this((sticky ? DynamiteContent.adhesive : DynamiteContent.thrown).get(), level, sticky);
        setPos(start);
        if (owner != null) setOwner(owner);
        this.fuse = fuse;
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    // The old RenderSnowball was registered on the base class with a fixed dynamite stack.
    @Override public ItemStack getItem() { return new ItemStack(DynamiteContent.normal.get()); }

    @Override protected InterpolationHandler createInterpolationHandler() {
        return LinearInterpolationHandler.create(this, 1);
    }

    @Override public Vec3 getMovementToShoot(double x, double y, double z, float speed, float inaccuracy) {
        double spread = inaccuracy * Dynamite.SPREAD;
        return new Vec3(x, y, z).normalize().add(random.nextGaussian() * spread, random.nextGaussian() * spread,
                random.nextGaussian() * spread).scale(speed);
    }

    @Override protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putInt("ic2Fuse", fuse);
        out.putInt("ic2GroundTicks", groundTicks);
        if (anchor != null) out.putLong("ic2Anchor", anchor.asLong());
    }
    @Override protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        fuse = Math.max(0, in.getIntOr("ic2Fuse", Dynamite.THROWN));
        groundTicks = Math.clamp(in.getIntOr("ic2GroundTicks", 0), 0, Dynamite.MAX_GROUND_TICKS);
        anchor = in.getLong("ic2Anchor").map(BlockPos::of).orElse(null);
    }

    @Override public void tick() {
        super.tick();
        if (isRemoved()) return;
        // Only the server draws random bounces and advances the fuse. A late viewer must not lose
        // a wet charge after 100 client ticks or see it jump away from its attachment point.
        if (!(level() instanceof ServerLevel server)) {
            if (getDeltaMovement().lengthSqr() > 0 && FluidContent.inWaterMaterial(this)) addBubbleParticles(position());
            return;
        }
        if (fuse <= 0) {
            explode(server);
            discard();
            return;
        }
        if (Dynamite.smoke(fuse)) server.sendParticles(ParticleTypes.SMOKE, getX(), getY() + .5, getZ(), 1, 0, 0, 0, 0);
        if (anchor != null && ++groundTicks >= Dynamite.MAX_GROUND_TICKS) {
            discard();
            return;
        }
        boolean attached = sticky && anchor != null;
        boolean held = attached && (!server.isLoaded(anchor) || !server.isEmptyBlock(anchor));
        boolean water = FluidContent.inWaterMaterial(this);
        fuse = Dynamite.advance(fuse, attached, water, held);
        if (attached) setDeltaMovement(Vec3.ZERO);
        if (held) return;

        Vec3 motion = getDeltaMovement();
        Vec3 end = position().add(motion);
        if (!server.isLoaded(BlockPos.containing(end))) return;
        var hit = server.clip(new ClipContext(position(), end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (hit.getType() == HitResult.Type.BLOCK) {
            anchor = hit.getBlockPos();
            var approach = hit.getLocation().subtract(position()).normalize();
            setPos(hit.getLocation().subtract(approach.scale(Dynamite.SETBACK)));
            motion = motion.multiply(Dynamite.bounce(random.nextFloat()), -.3F, Dynamite.bounce(random.nextFloat()));
        } else {
            setPos(end);
            anchor = null;
        }
        setDeltaMovement(motion.scale(water ? Dynamite.WATER_DRAG : Dynamite.AIR_DRAG).add(0, -Dynamite.GRAVITY, 0));
        updateRotation();
    }

    /** PointExplosion uses a fixed cube and damage, without vanilla radial falloff or knockback. */
    private void explode(ServerLevel server) {
        var owner = getOwner() instanceof LivingEntity living ? living : null;
        if (Explosions.cancelled(server, this, position(), Dynamite.POWER, owner, 0, 1.0)) return;
        var calculator = new ExplosionDamageCalculator();
        var damage = server.damageSources().explosion(this, owner);
        var blast = new ServerExplosion(server, this, damage, calculator, position(), Dynamite.POWER, true,
                Explosion.BlockInteraction.DESTROY);
        if (Explosions.hooks().canceled(server, blast)) return;
        var affected = new ArrayList<BlockPos>(27);
        var blocks = new HashMap<BlockPos, Block>();
        BlockPos origin = blockPosition();
        for (BlockPos cursor : BlockPos.betweenClosed(origin.offset(-1, -1, -1), origin.offset(1, 1, 1))) {
            if (!server.isInWorldBounds(cursor) || !server.isLoaded(cursor)) continue;
            var state = server.getBlockState(cursor);
            float resistance = calculator.getBlockExplosionResistance(blast, server, cursor, state, state.getFluidState())
                    .orElse(state.getBlock().getExplosionResistance());
            if (Dynamite.affected(resistance)) {
                var pos = cursor.immutable();
                affected.add(pos);
                blocks.put(pos, state.getBlock());
            }
        }
        var area = new AABB(position(), position()).inflate(2);
        var targets = server.getEntities(this, area, entity -> entity != owner && !entity.isSpectator());
        var original = new HashSet<>(targets);
        Explosions.hooks().detonate(server, blast, targets, affected);
        // Respect removals by a listener. Repeated entries must not damage or drop a second time.
        for (var target : targets)
            if (original.remove(target) && target.isAlive() && target.level() == server)
                target.hurtServer(server, damage, Dynamite.DAMAGE);
        var ignition = new ArrayList<BlockPos>();
        for (var pos : affected) {
            var block = blocks.remove(pos);
            if (block == null || !server.isLoaded(pos)) continue;
            var state = server.getBlockState(pos);
            if (!state.is(block)) continue;
            if (!state.isAir()) state.onExplosionHit(server, pos, blast, (item, at) -> Block.popResource(server, at, item));
            ignition.add(pos);
        }
        // PointExplosion passed causesFire=true to Explosion. Follow the vanilla post-destruction test.
        for (var pos : ignition)
            if (random.nextInt(3) == 0 && server.isEmptyBlock(pos) && server.getBlockState(pos.below()).isSolidRender())
                server.setBlockAndUpdate(pos, BaseFireBlock.getState(server, pos));
        gameEvent(GameEvent.EXPLODE);
        server.sendParticles(ParticleTypes.EXPLOSION, getX(), getY(), getZ(), 1, 0, 0, 0, 0);
        float pitch = (1F + (random.nextFloat() - random.nextFloat()) * .2F) * .7F;
        server.playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 4, pitch);
    }
}
