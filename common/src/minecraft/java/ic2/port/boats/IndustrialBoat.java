package ic2.port.boats;

import ic2.api.energy.ElectricDevice;
import ic2.port.energy.EnergizedItem;
import ic2.port.fluids.FluidContent;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;

/** Keep vanilla rowing, interpolation, passenger handling and movement packets. */
public final class IndustrialBoat extends Boat {
    public static final float STROKE = .04F;
    private static final EquipmentSlot[] ARMOR = {
            EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
    private final Hull hull;
    private boolean left, right, forward, backward, boosted;

    IndustrialBoat(EntityType<IndustrialBoat> type, Level level, Hull hull, Supplier<Item> drop) {
        super(type, level, drop);
        this.hull = hull;
    }

    public boolean electric() { return hull == Hull.ELECTRIC; }

    public boolean additionalSurface(Holder<Fluid> fluid) {
        return electric() && fluid.is(FluidTags.LAVA) || FluidContent.waterMaterial(fluid.value());
    }

    @Override protected boolean canAddPassenger(Entity passenger) {
        return super.canAddPassenger(passenger) && !(electric() && isEyeInFluid(FluidTags.LAVA));
    }

    @Override public void setInput(boolean left, boolean right, boolean forward, boolean backward) {
        super.setInput(left, right, forward, backward);
        this.left = left;
        this.right = right;
        this.forward = forward;
        this.backward = backward;
    }

    @Override public void tick() {
        if (electric()) {
            clearFire();
            for (var passenger : getIndirectPassengers()) passenger.clearFire();
            boosted = getControllingPassenger() instanceof Player driver && power(driver);
        }
        super.tick();
    }

    /** External discharge from exactly one equipped source, simulated for local prediction. */
    private boolean power(Player player) {
        if (!(player instanceof ServerPlayer server ? server.getLastClientInput().forward() : forward)) return false;
        for (var slot : ARMOR) {
            var stack = player.getItemBySlot(slot);
            if (stack.getItem() instanceof ElectricDevice device && device.canProvideEnergy()
                    && EnergizedItem.charge(stack) >= Hull.MOTOR_EU) {
                return level().isClientSide() || EnergizedItem.consume(stack, Hull.MOTOR_EU);
            }
        }
        return false;
    }

    @Override public void move(MoverType type, Vec3 motion) {
        // Correct the vanilla paddle impulse after controlBoat has updated the yaw.
        if (electric() && type == MoverType.SELF && level().isClientSide() && isLocalInstanceAuthoritative()
                && getControllingPassenger() instanceof Player) {
            double correction = hull.thrust(left, right, forward, backward, boosted)
                    - Hull.RUBBER.thrust(left, right, forward, backward, false);
            float angle = getYRot() * Mth.DEG_TO_RAD;
            motion = motion.add(Mth.sin(-angle) * correction, 0, Mth.cos(angle) * correction);
            setDeltaMovement(motion);
        }
        super.move(type, motion);
    }

    @Override protected void checkFallDamage(boolean landed, BlockState state, BlockPos pos) {
        boolean hardLanding = landed && fallDistance > 3 && !isPassenger() && !isInWater()
                && !(electric() && isInLava());
        super.checkFallDamage(landed, state, pos);
        if (hardLanding && !isRemoved() && level() instanceof ServerLevel server) {
            Item drop = getDropItem();
            if (hull.drop(true).equals(Hull.DAMAGED)) {
                if (server.getGameRules().get(GameRules.ENTITY_DROPS)) playSound(SoundEvents.ITEM_PICKUP, 16, 8);
                drop = BoatContent.damaged.get();
            }
            destroy(server, drop);
        }
    }
}
