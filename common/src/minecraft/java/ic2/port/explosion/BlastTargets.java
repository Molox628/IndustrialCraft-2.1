package ic2.port.explosion;

import ic2.port.equipment.Hazmat;
import ic2.port.materials.Radiation;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Compute exposure first, then allow protection handlers to remove targets before applying it. */
final class BlastTargets implements Blast.Exposure {
    private static final class Target {
        final Vec3 pos;
        final int distance;
        final boolean item;
        double damage;
        Target(Entity e,Vec3 origin) {
            pos=e.position();
            distance=(int)pos.distanceToSqr(origin);
            item=e instanceof ItemEntity;
        }
    }
    final List<Entity> entities=new ArrayList<>();
    private final List<Target> sorted=new ArrayList<>();
    private final Map<Entity,Target> direct=new IdentityHashMap<>();
    private final ServerExplosion event;
    private final int range;

    BlastTargets(ServerExplosion event,int range) {
        this.event=event;
        this.range=range;
        Vec3 center=event.center();
        int radius=(int)Math.ceil(event.radius()/.4);
        int size=Math.max(radius,range);
        for (Entity e:event.level().getEntities((Entity)null,new AABB(center,center).inflate(size))) {
            if (!(e instanceof LivingEntity || e instanceof ItemEntity) || e.isSpectator() || !e.isAlive()) continue;
            boolean affected=false;
            if (!e.ignoreExplosion(event) && e.getBoundingBox().intersects(new AABB(center,center).inflate(radius))) {
                var target=new Target(e,center);
                direct.put(e,target);
                sorted.add(target);
                affected=true;
            }
            // 1.12.2 queries EntityLiving here (the mob class, separate from players).
            if (affected || range>0 && e instanceof Mob) entities.add(e);
        }
        sorted.sort(Comparator.comparingInt(t->t.distance));
    }

    boolean empty() { return sorted.isEmpty(); }
    @Override public void hit(double x,double y,double z,int step,double remaining) {
        int low=0,high=sorted.size(),min=step==4 ? 0 : (step-5)*(step-5);
        while(low<high) {
            int mid=(low+high)>>>1;
            if(sorted.get(mid).distance<min) low=mid+1;
            else high=mid;
        }
        for(int i=low;i<sorted.size();i++) {
            Target target=sorted.get(i);
            if(target.distance>=(step+5)*(step+5)) break;
            if(target.item && target.damage>=5) continue;
            if(target.pos.distanceToSqr(x,y,z)<=25) target.damage+=4*remaining;
        }
    }

    void apply() {
        ServerLevel level=event.level();
        var seen=java.util.Collections.newSetFromMap(new IdentityHashMap<Entity,Boolean>());
        for(Entity entity:entities) {
            if(!seen.add(entity) || entity.level()!=level || !entity.isAlive()) continue;
            var t=direct.get(entity);
            if(t!=null && t.damage>0) {
                entity.hurtServer(level,event.getDamageSource(),(float)t.damage);
                if(!entity.isAlive()) continue;
                // Guard exact center hits against NaN and cap the whole impulse, including vertical motion.
                Vec3 delta=t.pos.subtract(event.center()).normalize().scale(Math.min(60,t.damage*.0875/4));
                entity.push(delta);
                if(entity instanceof ServerPlayer player) player.connection.send(new ClientboundSetEntityMotionPacket(player));
            }
            if(range>0 && entity instanceof Mob mob && !Hazmat.complete(mob)) {
                double d=mob.position().distanceTo(event.center());
                int hunger=(int)(120*(range-d)), radiation=(int)(80*(range/3-d));
                if(hunger>0) mob.addEffect(new MobEffectInstance(MobEffects.HUNGER,hunger,0));
                if(radiation>0) mob.addEffect(new MobEffectInstance(Radiation.effect(),radiation,0));
            }
        }
    }
}
