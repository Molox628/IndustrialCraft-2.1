package ic2.api.event;

import dev.architectury.event.Event;
import dev.architectury.event.EventFactory;
import java.util.function.Consumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Posted on the server before an IC2 blast. Both the source and the igniter can be absent. */
public final class ExplosionEvent {
    public static final Event<Consumer<ExplosionEvent>> START = EventFactory.createConsumerLoop(ExplosionEvent.class);
    private final Level world;
    public final Entity entity;
    public final Vec3 pos;
    public final double power;
    public final LivingEntity igniter;
    public final int radiationRange;
    public final double rangeLimit;
    private boolean canceled;

    public ExplosionEvent(Level world,Entity entity,Vec3 pos,double power,LivingEntity igniter,int radiationRange,double rangeLimit) {
        this.world=world; this.entity=entity; this.pos=pos; this.power=power;
        this.igniter=igniter; this.radiationRange=radiationRange; this.rangeLimit=rangeLimit;
    }
    public Level getWorld() { return world; }
    public void setCanceled(boolean canceled) { this.canceled=canceled; }
    public boolean isCanceled() { return canceled; }
}
