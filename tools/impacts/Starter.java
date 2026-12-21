package ic2test.start;

import com.mojang.authlib.GameProfile;
import dev.architectury.event.events.common.TickEvent;
import ic2.port.energy.EnergizedItem;
import ic2.port.equipment.ToolAttack;
import java.io.*;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.minecraft.stats.Stat;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import static net.minecraft.world.entity.EquipmentSlot.*;

/** Full-cooldown ServerPlayer.attack in an isolated dedicated server. No combat hook is bypassed. */
final class Starter extends ServerPlayer {
    private static final EquipmentSlot[] ARMOR={FEET,LEGS,CHEST,HEAD};
    private static final String[] PART={"boots","leggings","chestplate","helmet"};
    private static final String HEADER="target\tarmor\teffect\ttool\tcharge\tactive\tbaseDamage\thpBefore\thpAfter\tchargeAfter\tactiveAfter\tboots\tleggings\tchestplate\thelmet\terror"
            +"\tattackSpeed\tattackScale\thpLoss\tarmorPoints\ttoughness\tbarVisibleBefore\tbarWidthBefore\tbarColorBefore\tbarVisibleAfter\tbarWidthAfter\tbarColorAfter"
            +"\tbootsBefore\tleggingsBefore\tchestplateBefore\thelmetBefore\ttoolDamageBefore\ttoolDamageAfter\tinWorld\tattackDamageAfter\tattackSpeedAfter";
    private static boolean done;
    private static Method equipment;
    private static int warmup, cursor;
    private static List<String> inputs;

    private Starter(ServerLevel world,String name) {
        super(world.getServer(),world,new GameProfile(new UUID(0xb001L,name.hashCode()),name),ClientInformation.createDefault());
        connection=new ServerGamePacketListenerImpl(world.getServer(),new net.minecraft.network.Connection(PacketFlow.SERVERBOUND),
                this,CommonListenerCookie.createInitial(getGameProfile(),false)) {
            @Override public void send(Packet<?> packet) {}
        };
    }
    @Override public GameType gameMode() { return GameType.SURVIVAL; }
    @Override public void awardStat(Stat<?> stat,int amount) {}

    private static void require(boolean ok,String why) { if (!ok) throw new IllegalStateException(why); }
    private static ItemStack item(String id,int charge,boolean enabled) {
        if (id.equals("empty")) return ItemStack.EMPTY;
        var key=Identifier.parse(id.contains(":")?id:"ic2:"+id);
        var stack=new ItemStack(BuiltInRegistries.ITEM.getOptional(key).orElseThrow());
        if (enabled) CustomData.update(DataComponents.CUSTOM_DATA,stack,t->t.putBoolean("active",true));
        if (charge>0) require(EnergizedItem.addCraftingCharge(stack,charge)==charge,"charge "+id+" "+charge);
        if (id.equals("nano_saber") || id.equals("chainsaw")) ToolAttack.chargeChanged(stack);
        return stack;
    }
    private static int charge(ItemStack stack) {return stack.isEmpty()?-1:EnergizedItem.charge(stack);}
    private static boolean active(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getBooleanOr("active",false);
    }
    private static String bar(ItemStack stack) {
        if (stack.isEmpty() || !stack.isBarVisible()) return "false\t-1\t-";
        return "true\t"+stack.getBarWidth()+"\t"+Integer.toHexString(stack.getBarColor());
    }
    private static ItemStack piece(String kit,int index) {
        if (kit.equals("none")) return ItemStack.EMPTY;
        if (kit.equals("hazmat")) return item(index==0?"rubber_boots":"hazmat_"+PART[index],0,false);
        if (kit.equals("iron") || kit.equals("diamond")) return item("minecraft:"+kit+"_"+PART[index],0,false);
        return item(kit.replace("_empty","")+"_"+PART[index],kit.endsWith("_empty")?0:100000,false);
    }
    private static String pieces(LivingEntity victim,String kit) {
        var values=new StringJoiner("\t");
        for (var slot:ARMOR) {
            var stack=victim.getItemBySlot(slot);
            int value=stack.isEmpty()?(kit.equals("none")?-1:-2):
                (kit.startsWith("nano")||kit.startsWith("quantum")?charge(stack):stack.getDamageValue());
            values.add(Integer.toString(value));
        }
        return values.toString();
    }

    private static LivingEntity victim(ServerLevel world,String type) {
        return switch(type) {
            case "player" -> new Starter(world,"ImpactTarget");
            case "cow" -> EntityTypes.COW.create(world,EntitySpawnReason.COMMAND);
            case "zombie" -> EntityTypes.ZOMBIE.create(world,EntitySpawnReason.COMMAND);
            case "iron_golem" -> EntityTypes.IRON_GOLEM.create(world,EntitySpawnReason.COMMAND);
            default -> throw new IllegalArgumentException(type);
        };
    }
    private static void add(ServerLevel world,LivingEntity entity,double z) {
        entity.setPos(8.5,201,z);
        entity.setOnGround(true);
        entity.setInvulnerableTime(0);
        entity.setPermanentlyInvulnerable(false);
        if (entity instanceof ServerPlayer player) {
            world.addNewPlayer(player);
            player.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
            require(player.connection.hasClientLoaded(),"test player did not complete the server load step");
        }
        else require(world.addFreshEntity(entity),"entity spawn");
        require(world.getEntity(entity.getId())==entity,"missing entity in server level");
    }
    private static void remove(ServerLevel world,LivingEntity entity) {
        if (entity instanceof ServerPlayer p) world.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED);
        else entity.discard();
    }
    private static EnumMap<EquipmentSlot,ItemStack> emptySlots() {
        var map=new EnumMap<EquipmentSlot,ItemStack>(EquipmentSlot.class);
        for(var slot:EquipmentSlot.VALUES) map.put(slot,ItemStack.EMPTY);
        return map;
    }
    private void sample(ServerLevel world,String input,LivingEntity target,PrintWriter out) throws Exception {
        String[] row=input.split("\t",-1);
        String kit=row[1], effect=row[2], tool=row[3];
        int initial=Integer.parseInt(row[4]);
        var weapon=item(tool,initial,Boolean.parseBoolean(row[5]));
        setItemSlot(MAINHAND,weapon);
        var old=emptySlots();
        var changed=collectEquipmentChanges(old);
        if (changed!=null) changed.forEach((slot,stack)->old.put(slot,stack.copy()));
        for(int i=0;i<4;i++) target.setItemSlot(ARMOR[i],piece(kit,i));
        // Invoke the vanilla equipment synchronizer once before combat, without running a mob AI tick.
        equipment.invoke(target,emptySlots());
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
        target.setHealth(200);
        if (effect.equals("strength")) require(addEffect(new MobEffectInstance(MobEffects.STRENGTH,600,0)),"strength");
        if (effect.equals("resistance")) require(target.addEffect(new MobEffectInstance(MobEffects.RESISTANCE,600,0)),"resistance");
        double damage=getAttributeValue(Attributes.ATTACK_DAMAGE),speed=getAttributeValue(Attributes.ATTACK_SPEED);
        int armor=target.getArmorValue();
        double toughness=target.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
        var before=pieces(target,kit);
        var indicator=bar(weapon);
        int wear=weapon.getDamageValue();
        attackStrengthTicker=1000;
        float scale=getAttackStrengthScale(.5F);
        require(scale==1 && onGround()&&!isSprinting(),"invalid attack conditions");
        require(charge(weapon)==initial && active(weapon)==Boolean.parseBoolean(row[5]),"weapon not initialized");
        float hp=target.getHealth();
        require(hp==200 && !target.isInvulnerable(),"invalid victim "+hp);
        boolean inWorld=world.getEntity(getId())==this && world.getEntity(target.getId())==target;
        require(inWorld,"unregistered combatant");
        require(!target.isInvulnerableTo(world,damageSources().playerAttack(this)),"spawn immunity");
        if (target instanceof ServerPlayer p) require(p.canHarmPlayer(this),"PvP disabled");
        attack(target);
        float after=target.getHealth();
        if(kit.equals("none")) require(after < hp,"no damage on bare target "+input);
        collectEquipmentChanges(old);
        out.println(input+"\t"+damage+"\t"+hp+"\t"+after+"\t"+charge(weapon)+"\t"+active(weapon)+"\t"+pieces(target,kit)+"\t"
                +"\t"+speed+"\t"+scale+"\t"+(hp-after)+"\t"+armor+"\t"+toughness+"\t"+indicator+"\t"+bar(weapon)
                +"\t"+before+"\t"+wear+"\t"+weapon.getDamageValue()+"\t"+inWorld+"\t"+getAttributeValue(Attributes.ATTACK_DAMAGE)
                +"\t"+getAttributeValue(Attributes.ATTACK_SPEED));
    }
    static void register(){
        if(!Files.isRegularFile(Path.of("impacts.input")))return;
        TickEvent.SERVER_POST.register(server->{
            if(done)return;
            if(warmup++==0) {
                server.overworld().setChunkForced(0,0,true);
                return;
            }
            if(!server.overworld().isPositionEntityTicking(new BlockPos(8,200,8)) && warmup<400) return;
            try {
                var world=server.overworld();
                if (inputs==null) {
                    var center=new BlockPos(8,200,8);
                    world.getChunkAt(center);
                    require(world.isPositionEntityTicking(center),"arena chunk not loaded");
                    require(world.isEmptyBlock(center),"not the blank test arena");
                    for(int x=6;x<=10;x++) for(int z=6;z<=12;z++)
                        world.setBlockAndUpdate(new BlockPos(x,200,z),Blocks.STONE.defaultBlockState());
                    equipment=LivingEntity.class.getDeclaredMethod("collectEquipmentChanges",Map.class);
                    equipment.setAccessible(true);
                    inputs=Files.readAllLines(Path.of("impacts.input"));
                    Files.writeString(Path.of("out.tsv"),HEADER+"\n");
                }
                try(var output=new PrintWriter(Files.newBufferedWriter(Path.of("out.tsv"),StandardOpenOption.APPEND))) {
                    int next=Math.min(inputs.size(),cursor+16);
                    for(;cursor<next;cursor++) {
                        String input=inputs.get(cursor);
                        var actor=new Starter(world,"ImpactActor");
                        var target=victim(world,input.split("\t")[0]);
                        add(world,actor,8.5);
                        add(world,target,10.5);
                        try { actor.sample(world,input,target,output); }
                        catch(Throwable e){System.out.println("IC2_IMPACT_FAILED "+input);throw e;}
                        finally {remove(world,target);remove(world,actor);}
                    }
                    if(output.checkError()) throw new IOException("write to out.tsv failed");
                }
                if(cursor%256==0) System.out.println("IC2_IMPACT_PROGRESS "+cursor);
                if(cursor<inputs.size())return;
                System.out.println("IC2_IMPACT_PASS "+cursor+" full-power attacks");
            }catch(Throwable ex){ex.printStackTrace();}
            done=true;
            System.out.println("IC2_IMPACT_END");
        });
    }
}
