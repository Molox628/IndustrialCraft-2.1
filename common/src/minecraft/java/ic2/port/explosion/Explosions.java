package ic2.port.explosion;

import ic2.api.event.ExplosionEvent;
import ic2.port.audio.AudioContent;
import ic2.port.explosion.Blast.Type;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

public final class Explosions {
    private static final ResourceKey<DamageType> NUKE=ResourceKey.create(Registries.DAMAGE_TYPE,
            Identifier.fromNamespaceAndPath("ic2","nuke"));
    private static final ExplosionDamageCalculator CALCULATOR=new ExplosionDamageCalculator();
    public interface Hooks {
        default boolean canceled(ServerLevel level,ServerExplosion event) {
            return dev.architectury.event.events.common.ExplosionEvent.PRE.invoker().explode(level,event).isFalse();
        }
        default void detonate(ServerLevel level,ServerExplosion event,List<Entity> entities,List<BlockPos> blocks) {
            dev.architectury.event.events.common.ExplosionEvent.DETONATE.invoker().explode(level,event,entities);
        }
    }
    private static Hooks hooks=new Hooks() {};
    public static Hooks hooks() { return hooks; }
    public static void setHooks(Hooks adapter) { hooks=Objects.requireNonNull(adapter); }

    public static boolean cancelled(ServerLevel level,Entity source,Vec3 center,float power,LivingEntity igniter,
                                    int range,double limit) {
        var notification=new ExplosionEvent(level,source,center,power,igniter,range,limit);
        ExplosionEvent.START.invoker().accept(notification);
        return notification.isCanceled();
    }

    public static void overload(ServerLevel level,BlockPos pos,float power) {
        run(level,null,Vec3.atCenterOf(pos),power,.75f,null,Type.ELECTRICAL,0);
    }
    public static void heat(ServerLevel level,BlockPos pos,float power) {
        run(level,null,Vec3.atCenterOf(pos),power,power>1 ? .01f : 1f,null,Type.HEAT,0);
    }
    public static void reactor(ServerLevel level,BlockPos pos,float power) {
        run(level,null,Vec3.atCenterOf(pos),power,.01f,null,Type.NUCLEAR,0);
    }
    public static boolean explode(ServerLevel level,Entity source,Vec3 center,float power,float dropRate,LivingEntity igniter) {
        return run(level,source,center,power,dropRate,igniter,Type.NORMAL,0);
    }
    public static boolean charge(ServerLevel level,Entity source,Vec3 center,float power,float rate,LivingEntity igniter,int range) {
        return run(level,source,center,power,rate,igniter,range>0 ? Type.NUCLEAR : Type.NORMAL,range);
    }

    private static ServerExplosion event(ServerLevel level,Entity source,Vec3 center,float power,LivingEntity igniter,Type type) {
        DamageSource damage=type==Type.NUCLEAR
                ? new DamageSource(level.registryAccess().getOrThrow(NUKE),source,igniter)
                : level.damageSources().explosion(source,igniter);
        return new ServerExplosion(level,source,damage,CALCULATOR,center,power,false,Explosion.BlockInteraction.DESTROY) {
            @Override public LivingEntity getIndirectSourceEntity() { return igniter; }
        };
    }

    /** A laser hitting an explosive invokes its native chain reaction without another block drop. */
    public static void hit(ServerLevel level,BlockPos pos,Entity source,LivingEntity igniter) {
        if(!level.hasChunkAt(pos)) return;
        var impact=event(level,source,Vec3.atCenterOf(pos),1,igniter,Type.NORMAL);
        level.getBlockState(pos).onExplosionHit(level,pos,impact,(stack,location)->{});
    }

    private static boolean run(ServerLevel level,Entity source,Vec3 center,float strength,float dropRate,
                               LivingEntity igniter,Type type,int range) {
        if(!(strength>0) || !Float.isFinite(strength) || !Double.isFinite(center.lengthSqr())) return false;
        float power=Math.min(strength,Blast.MAX_POWER);
        if(cancelled(level,source,center,power,igniter,range,power/.4)) return false;
        var event=event(level,source,center,power,igniter,type);
        if(hooks.canceled(level,event)) return false;
        var blast=new Blast(center.x,center.y,center.z,power,level.getMinY(),level.getMaxY());
        var targets=new BlastTargets(event,range);
        blast.trace(new BlastTerrain(event,type,CALCULATOR),targets.empty() ? null : targets);
        var states=new Long2ObjectOpenHashMap<BlockState>();
        List<BlockPos> blocks=new ArrayList<>();
        blast.forEach((x,y,z,consumed)->{
            var pos=new BlockPos(x,y,z);
            states.put(pos.asLong(),level.getBlockState(pos));
            blocks.add(pos);
        });
        hooks.detonate(level,event,targets.entities,blocks);
        level.gameEvent(GameEvent.EXPLODE,center,GameEvent.Context.of(source));
        targets.apply();
        effects(level,center,type);
        BlastDrops drops=new BlastDrops(level,dropRate);
        for(var pos:blocks) {
            // A listener may repeat a position. A neighbor may have broken or replaced it already.
            var state=states.remove(pos.asLong());
            if(state==null || !level.hasChunkAt(pos) || !level.getBlockState(pos).is(state.getBlock())) continue;
            drops.consumed=blast.consumed(pos.getX(),pos.getY(),pos.getZ());
            level.getBlockState(pos).onExplosionHit(level,pos,event,drops);
        }
        drops.spawn();
        return true;
    }

    private static void effects(ServerLevel level,Vec3 center,Type type) {
        BlockPos pos=BlockPos.containing(center);
        switch(type) {
            case ELECTRICAL -> AudioContent.play(level,pos,"Machines/MachineOverload.ogg");
            case NUCLEAR -> AudioContent.play(level,pos,"Tools/NukeExplosion.ogg");
            default -> level.playSound(null,pos,type==Type.HEAT ? SoundEvents.FIRE_EXTINGUISH : SoundEvents.GENERIC_EXPLODE.value(),
                    SoundSource.BLOCKS,4f,(1+(level.getRandom().nextFloat()-level.getRandom().nextFloat())*.2f)*.7f);
        }
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER,center.x,center.y,center.z,1,0,0,0,0);
    }

    private Explosions() {}
}
