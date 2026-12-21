package ic2.port.mining;

import ic2.api.event.LaserEvent;
import ic2.port.explosion.Explosions;
import ic2.port.fluids.FluidContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The client tracks a straight flight. All impacts, drops and mutable IC² events run on the server. */
public final class LaserProjectile extends Projectile {
    private ServerPlayer shooter;
    private LaserFlight flight;
    private int ticksInAir;

    LaserProjectile(EntityType<? extends LaserProjectile> type, Level level) { super(type, level); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    static boolean launch(ServerPlayer player, ItemStack tool, LaserFlight initial, Vec3 eye, Vec3 direction) {
        var world = player.level();
        var shot = new LaserProjectile(MiningContent.laser.get(), world);
        shot.shooter = player;
        shot.setOwner(player);
        shot.setPos(eye.add(direction.scale(.2)));
        shot.setDeltaMovement(direction.normalize());
        shot.setYRot((float)Math.toDegrees(Math.atan2(direction.x, direction.z)));
        shot.setXRot((float)Math.toDegrees(Math.atan2(direction.y, direction.horizontalDistance())));
        shot.setOldPosAndRot();
        var event = new LaserEvent.LaserShootEvent(world, shot, player, initial.range(), initial.power(),
                initial.blockBreaks(), initial.explosive(), initial.smelt(), tool);
        LaserEvent.SHOOT.invoker().accept(event);
        if (event.isCanceled() || shot.isRemoved() || !loaded(world, shot.blockPosition())) return false;
        shot.apply(event);
        return world.addFreshEntity(shot);
    }

    private static boolean loaded(ServerLevel world, BlockPos pos) {
        return world.isInWorldBounds(pos) && world.getWorldBorder().isWithinBounds(pos)
                && world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    private LivingEntity owner() { return getOwner() instanceof LivingEntity living ? living : shooter; }
    private void apply(LaserEvent event) {
        if (event.owner != null && event.owner.level() == level()) setOwner(event.owner);
        flight = new LaserFlight(event.range, event.power, event.blockBreaks, event.explosive, event.smelt);
    }

    @Override public void tick() {
        super.tick();
        if (isRemoved()) return;
        Vec3 motion = getDeltaMovement();
        Vec3 next = position().add(motion);
        if (!(level() instanceof ServerLevel world)) {
            setPos(next);
            return;
        }
        if (flight == null || shooter == null || shooter.isRemoved() || shooter.level() != world
                || !shooter.mayBuild() || shooter.isSpectator() || !loaded(world, blockPosition())) {
            discard();
            return;
        }
        // Exhaustion is tested at the start of the following tick, including the explosive mode.
        if (flight.spent()) {
            if (flight.explosive()) explode(world);
            else discard();
            return;
        }
        BlockPos end = BlockPos.containing(next);
        if (!loaded(world, end) || !loaded(world, new BlockPos(getBlockX(), end.getY(), end.getZ()))
                || !loaded(world, new BlockPos(end.getX(), end.getY(), getBlockZ()))) {
            discard();
            return;
        }
        ticksInAir++;
        var block = world.clip(new ClipContext(position(), next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        boolean solid = block.getType() == HitResult.Type.BLOCK;
        Entity target = firstTarget(world, solid ? block.getLocation() : next);
        if (flight.explosive() && (solid || target != null)) {
            explode(world);
            return;
        }
        if (target != null && hitEntity(world, target)) return;
        boolean clear = !solid || !hitBlock(world, block);
        if (isRemoved()) return;
        setPos(next);
        flight = flight.advance(motion.length(), clear);
        var fluid = world.getFluidState(end);
        if (fluid.is(Fluids.WATER) || FluidContent.inWaterMaterial(this)) discard();
    }

    private Entity firstTarget(ServerLevel world, Vec3 end) {
        var bounds = getBoundingBox().expandTowards(getDeltaMovement()).inflate(1);
        double nearest = Double.POSITIVE_INFINITY;
        Entity found = null;
        Entity owner = getOwner();
        for (var candidate : world.getEntities(this, bounds, Entity::canBeHitByProjectile)) {
            if (candidate == owner && ticksInAir < 5) continue;
            var box = candidate.getBoundingBox().inflate(.3);
            Vec3 hit = box.contains(position()) ? position() : box.clip(position(), end).orElse(null);
            if (hit != null && position().distanceToSqr(hit) < nearest) {
                nearest = position().distanceToSqr(hit);
                found = candidate;
            }
        }
        return found;
    }

    private boolean hitEntity(ServerLevel world, Entity target) {
        var hit = new LaserEvent.LaserHitsEntityEvent(world, this, owner(), flight.range(), flight.power(),
                flight.blockBreaks(), flight.explosive(), flight.smelt(), target);
        LaserEvent.HIT_ENTITY.invoker().accept(hit);
        if (hit.isCanceled() && hit.passThrough && !isRemoved()) return false;
        if (!hit.isCanceled() && !isRemoved()) {
            apply(hit);
            target = hit.hitEntity;
            if (target != null && target.level() == world && !target.isRemoved() && flight.damage() > 0
                    && (!(target instanceof Player victim) || shooter.canHarmPlayer(victim) && !victim.isCreative())) {
                var type = world.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DamageTypes.ARROW);
                target.igniteForSeconds(flight.fireSeconds());
                target.hurtServer(world, new DamageSource(type, this, owner()), flight.damage());
            }
        }
        discard();
        return true;
    }

    private boolean hitBlock(ServerLevel world, BlockHitResult result) {
        var original = result.getBlockPos().immutable();
        var state = world.getBlockState(original);
        var tile = world.getBlockEntity(original);
        var hit = new LaserEvent.LaserHitsBlockEvent(world, this, owner(), flight.range(), flight.power(),
                flight.blockBreaks(), flight.explosive(), flight.smelt(), original, result.getDirection(),
                .9f, true, true);
        LaserEvent.HIT_BLOCK.invoker().accept(hit);
        if (hit.isCanceled() || isRemoved() || hit.pos == null || !loaded(world, hit.pos)) {
            discard();
            return true;
        }
        apply(hit);
        // An add-on can explicitly redirect the event. Otherwise permissions must still match
        // the original collision, even if the listener already harvested or replaced that block.
        hit.pos = hit.pos.immutable();
        if (!original.equals(hit.pos)) {
            state = world.getBlockState(hit.pos);
            tile = world.getBlockEntity(hit.pos);
        }
        if (!LaserImpact.permitted(world, shooter, hit.pos, state, tile) || isRemoved()) {
            discard();
            return true;
        }
        if (LaserImpact.transparent(state)) return false;
        float hardness = state.getDestroySpeed(world, hit.pos);
        if (hardness < 0) {
            discard();
            return true;
        }
        flight = flight.hit(hardness);
        // Zero still breaks this block. A negative result leaves it intact.
        if (flight.power() < 0 || !hit.removeBlock) return true;
        switch (LaserImpact.breakBlock(world, shooter, owner(), this, state, tile, hit)) {
            case FAILED -> discard();
            case SMELTED -> flight = flight.smelted();
            case BROKEN -> {}
        }
        return true;
    }

    private void explode(ServerLevel world) {
        var event = new LaserEvent.LaserExplodesEvent(world, this, owner(), flight.range(), flight.power(),
                flight.blockBreaks(), flight.explosive(), flight.smelt(), 5, .85f, .55f);
        LaserEvent.EXPLODE.invoker().accept(event);
        if (!event.isCanceled() && !isRemoved() && shooter.mayInteract(world, blockPosition())) {
            apply(event);
            Explosions.explode(world, this, position(), event.explosionPower, event.explosionDropRate, owner());
        }
        discard();
    }
}
