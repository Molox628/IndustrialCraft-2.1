package ic2.api.event;

import dev.architectury.event.Event;
import dev.architectury.event.EventFactory;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Synchronous, server-side IC² laser hooks. Register a consumer on SHOOT, HIT_BLOCK, HIT_ENTITY
 * or EXPLODE. Listeners may change the shot properties before the action takes effect.
 * A canceled hit consumes the beam unless a canceled entity hit sets passThrough.
 */
public class LaserEvent {
    public static final Event<Consumer<LaserShootEvent>> SHOOT = EventFactory.createConsumerLoop(LaserShootEvent.class);
    public static final Event<Consumer<LaserHitsBlockEvent>> HIT_BLOCK = EventFactory.createConsumerLoop(LaserHitsBlockEvent.class);
    public static final Event<Consumer<LaserHitsEntityEvent>> HIT_ENTITY = EventFactory.createConsumerLoop(LaserHitsEntityEvent.class);
    public static final Event<Consumer<LaserExplodesEvent>> EXPLODE = EventFactory.createConsumerLoop(LaserExplodesEvent.class);

    private final Level world;
    public final Entity lasershot;
    public LivingEntity owner;
    public float range, power;
    public int blockBreaks;
    public boolean explosive, smelt;
    private boolean canceled;

    public LaserEvent(Level world, Entity shot, LivingEntity owner, float range, float power,
                      int blockBreaks, boolean explosive, boolean smelt) {
        this.world = world;
        this.lasershot = shot;
        this.owner = owner;
        this.range = range;
        this.power = power;
        this.blockBreaks = blockBreaks;
        this.explosive = explosive;
        this.smelt = smelt;
    }

    public Level getWorld() { return world; }
    public boolean isCanceled() { return canceled; }
    public void setCanceled(boolean value) { canceled = value; }

    public static class LaserShootEvent extends LaserEvent {
        public final ItemStack laserItem;

        public LaserShootEvent(Level world, Entity shot, LivingEntity owner, float range, float power,
                               int blockBreaks, boolean explosive, boolean smelt, ItemStack laserItem) {
            super(world, shot, owner, range, power, blockBreaks, explosive, smelt);
            this.laserItem = laserItem;
        }
    }

    public static class LaserHitsBlockEvent extends LaserEvent {
        public BlockPos pos;
        public final Direction side;
        public boolean removeBlock, dropBlock;
        public float dropChance;

        public LaserHitsBlockEvent(Level world, Entity shot, LivingEntity owner, float range, float power,
                                   int blockBreaks, boolean explosive, boolean smelt, BlockPos pos, Direction side,
                                   float dropChance, boolean removeBlock, boolean dropBlock) {
            super(world, shot, owner, range, power, blockBreaks, explosive, smelt);
            this.pos = pos;
            this.side = side;
            this.dropChance = dropChance;
            this.removeBlock = removeBlock;
            this.dropBlock = dropBlock;
        }
    }

    public static class LaserHitsEntityEvent extends LaserEvent {
        public Entity hitEntity;
        public boolean passThrough;

        public LaserHitsEntityEvent(Level world, Entity shot, LivingEntity owner, float range, float power,
                                    int blockBreaks, boolean explosive, boolean smelt, Entity hitEntity) {
            super(world, shot, owner, range, power, blockBreaks, explosive, smelt);
            this.hitEntity = hitEntity;
        }
    }

    public static class LaserExplodesEvent extends LaserEvent {
        public float explosionPower, explosionDropRate;
        /** 2.8.222 supplies this value to listeners but its normal IC² blast computes damage itself. */
        public float explosionEntityDamage;

        public LaserExplodesEvent(Level world, Entity shot, LivingEntity owner, float range, float power,
                                  int blockBreaks, boolean explosive, boolean smelt, float explosionPower,
                                  float explosionDropRate, float explosionEntityDamage) {
            super(world, shot, owner, range, power, blockBreaks, explosive, smelt);
            this.explosionPower = explosionPower;
            this.explosionDropRate = explosionDropRate;
            this.explosionEntityDamage = explosionEntityDamage;
        }
    }
}
