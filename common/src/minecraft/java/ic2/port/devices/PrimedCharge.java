package ic2.port.devices;

import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import ic2.port.config.ExperimentalConfig;
import ic2.port.energy.EnergizedItem;
import ic2.port.explosion.Blast;
import ic2.port.explosion.Explosions;
import ic2.port.materials.WrenchItem;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/** A primed charge owns its configuration. It never holds or returns recipe inputs. */
public final class PrimedCharge extends PrimedTnt {
    static RegistrySupplier<EntityType<PrimedCharge>> itnt,nuke;
    private final boolean large;
    private float power;
    private int range;
    private UUID owner;

    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("ic2",name); }

    static void register() {
        var types=DeferredRegister.create("ic2",Registries.ENTITY_TYPE);
        itnt=types.register("itnt",()->type("itnt",false));
        nuke=types.register("nuke",()->type("nuke",true));
        types.register();
    }
    private static EntityType<PrimedCharge> type(String name,boolean large) {
        return EntityType.Builder.<PrimedCharge>of((type,level)->new PrimedCharge(type,level,large),MobCategory.MISC)
                .sized(.98f,.98f).clientTrackingRange(10).updateInterval(1)
                .build(ResourceKey.create(Registries.ENTITY_TYPE,id(name)));
    }
    private PrimedCharge(EntityType<PrimedCharge> type,Level level,boolean large) {
        super(type,level);
        this.large=large;
        power=large ? 0 : 5.5f;
        setFuse(large ? 300 : 60);
        setBlockState(BuiltInRegistries.BLOCK.getOptional(id(large ? "nuke" : "itnt")).orElseThrow().defaultBlockState());
    }

    static PrimedCharge create(ServerLevel level,Vec3 pos,boolean large,float power,int range,
                               LivingEntity igniter,boolean shortFuse,int migratedTicks) {
        var charge=new PrimedCharge((large?nuke:itnt).get(),level,large);
        charge.setPos(pos);
        charge.power=power;
        charge.range=range;
        if(igniter!=null) charge.owner=igniter.getUUID();
        if(shortFuse) charge.setFuse(level.getRandom().nextInt(Math.max(1,charge.getFuse()/4))+charge.getFuse()/8);
        if(migratedTicks>0) {
            charge.setFuse(migratedTicks-1);
        } else {
            // 2.8.222 draws a 0..2pi angle and then applies another degree conversion.
            var angle=level.getRandom().nextDouble()*Math.PI*2*Math.PI/180;
            charge.setDeltaMovement(-Math.sin(angle)*.02,.2,-Math.cos(angle)*.02);
        }
        return charge;
    }

    @Override public LivingEntity getOwner() {
        if(owner!=null && level() instanceof ServerLevel server && server.getEntity(owner) instanceof LivingEntity living)
            return living;
        return null;
    }

    @Override public void tick() {
        if(isRemoved()) return;
        applyGravity();
        move(MoverType.SELF,getDeltaMovement());
        Vec3 velocity=getDeltaMovement().scale(.98);
        setDeltaMovement(onGround() ? velocity.multiply(.7,-.5,.7) : velocity);
        int fuse=getFuse();
        if(fuse>0) {
            setFuse(fuse-1);
            if(level().isClientSide()) level().addParticle(ParticleTypes.SMOKE,getX(),getY()+.5,getZ(),0,0,0);
            return;
        }
        if(level() instanceof ServerLevel server) {
            var igniter=getOwner();
            discard();
            if(large) {
                if(!ExperimentalConfig.flag("protection/enableNuke",true)) return;
                power=Math.min(power,(float)ExperimentalConfig.number("protection/nukeExplosionPowerLimit",60));
            }
            Explosions.charge(server,this,position(),power,large?.05f:.9f,igniter,range);
        }
    }

    @Override public InteractionResult interact(Player player,InteractionHand hand,Vec3 hit) {
        if(!large || !isAlive() || player.isSpectator() || !player.isAlive()
                || !player.isWithinEntityInteractionRange(this,1) || !level().mayInteract(player,blockPosition()))
            return InteractionResult.PASS;
        var stack=player.getItemInHand(hand);
        boolean electric=BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id("electric_wrench"));
        if(electric ? EnergizedItem.charge(stack)<100 : !(stack.getItem() instanceof WrenchItem) || WrenchItem.isPrecision(stack))
            return InteractionResult.PASS;
        if(!level().isClientSide()) {
            discard();
            if (electric) EnergizedItem.consume(stack,100);
            else stack.hurtAndBreak(1,player,hand);
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putInt("ic2Fuse",getFuse());
        out.putFloat("ic2Power",power);
        out.putInt("ic2Range",range);
        if(owner!=null) out.store("ic2Igniter",UUIDUtil.CODEC,owner);
    }

    @Override protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        setFuse(Math.clamp(in.getIntOr("ic2Fuse",getFuse()),0,large ? 300 : 60));
        power=Math.clamp(in.getFloatOr("ic2Power",large ? 0 : 5.5f),0,Blast.MAX_POWER);
        if(!Float.isFinite(power)) power=0;
        range=large ? Math.clamp(in.getIntOr("ic2Range",0),0,384) : 0;
        owner=in.read("ic2Igniter",UUIDUtil.CODEC).orElse(null);
    }
}
