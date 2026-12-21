package ic2test.cells;

import com.mojang.authlib.GameProfile;
import dev.architectury.event.events.common.CommandRegistrationEvent;
import ic2.api.event.ExplosionEvent;
import ic2.port.devices.PrimedCharge;
import ic2.port.explosion.Explosions;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** These hooks are installed only in the disposable server process. */
final class ExplosionProbe extends Player {
    private static final BlockPos SITE=new BlockPos(8,192,8);
    private static final AABB REGION=new AABB(SITE).inflate(6);
    private static final Vec3 CENTER=Vec3.atCenterOf(SITE);
    private static boolean veto,archVeto;
    private static int starts,detonations;
    private final ServerLevel world;

    private ExplosionProbe(ServerLevel level) {
        super(level,new GameProfile(UUID.randomUUID(),"Blaster"));
        world=level;
        setPos(CENTER.add(0,-.5,1.5));
    }
    @Override public GameType gameMode() { return GameType.SURVIVAL; }
    static void register() {
        ExplosionEvent.START.register(event->{
            if(event.pos.equals(CENTER)) {
                starts++;
                if(veto) event.setCanceled(true);
            }
        });
        dev.architectury.event.events.common.ExplosionEvent.PRE.register((world,event)->{
            if(archVeto && event.center().equals(CENTER)) return dev.architectury.event.EventResult.interruptFalse();
            return dev.architectury.event.EventResult.pass();
        });
        dev.architectury.event.events.common.ExplosionEvent.DETONATE.register((world,event,list)->{
            if(event.center().equals(CENTER)) detonations++;
        });
        CommandRegistrationEvent.EVENT.register((dispatcher,build,selection)->dispatcher.register(
                Commands.literal("ic2_check_explosion").executes(context->{
                    try { new ExplosionProbe(context.getSource().getLevel()).verify(); BlastFixtures.verify(context.getSource().getLevel()); }
                    catch(RuntimeException|AssertionError e) {
                        e.printStackTrace();
                        context.getSource().sendFailure(Component.literal("IC2_EXPLOSION_FAIL "+e));
                        return 0;
                    } finally { veto=archVeto=false; }
                    context.getSource().sendSuccess(()->Component.literal("IC2_EXPLOSION_PASS"),false);
                    return 1;
                })));
    }
    private void check(boolean pass,String message) {
        if(!pass) throw new AssertionError(message+" at "+SITE+" "+world.getBlockState(SITE));
    }
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("ic2",name); }
    private static ItemStack item(String name,int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(id(name)).orElseThrow(),count);
    }
    private Container place(String id) {
        var block=BuiltInRegistries.BLOCK.getOptional(id(id)).orElseThrow();
        check(world.setBlockAndUpdate(SITE,block.defaultBlockState()),"place "+id);
        return (Container)world.getBlockEntity(SITE);
    }
    private PrimedCharge one(int min,int max) {
        var charges=world.getEntitiesOfClass(PrimedCharge.class,REGION);
        check(charges.size()==1,"expected a single primed entity, got "+charges);
        var charge=charges.getFirst();
        check(charge.getFuse()>=min && charge.getFuse()<=max,"invalid fuse "+charge.getFuse());
        check(world.isEmptyBlock(SITE),"priming kept block");
        check(world.getEntitiesOfClass(ItemEntity.class,REGION).isEmpty(),"priming duplicated block or contents");
        return charge;
    }
    private void click() {
        var hit=new BlockHitResult(CENTER.add(0,0,.5),Direction.SOUTH,SITE,false);
        check(world.getBlockState(SITE).useItemOn(getMainHandItem(),world,this,InteractionHand.MAIN_HAND,hit)
                .consumesAction(),"ignition click");
    }

    void verify() {
        check(world.isEmptyBlock(SITE),"occupied test site");
        starts=detonations=0;
        world.setBlockAndUpdate(SITE,Blocks.COBBLESTONE.defaultBlockState());
        veto=true;
        check(!Explosions.explode(world,null,CENTER,5,1,null),"IC2 pre cancellation");
        veto=false;
        archVeto=true;
        check(!Explosions.explode(world,null,CENTER,5,1,null),"Architectury pre cancellation");
        archVeto=false;
        check(world.getBlockState(SITE).is(Blocks.COBBLESTONE) && starts==2 && detonations==0,"veto effects");
        var previous=Explosions.hooks();
        world.setBlockAndUpdate(SITE.above(),Blocks.GLASS.defaultBlockState());
        try {
            Explosions.setHooks(new Explosions.Hooks() {
                @Override public boolean canceled(ServerLevel level,ServerExplosion event) {
                    return previous.canceled(level,event);
                }
                @Override public void detonate(ServerLevel level,ServerExplosion event,List<Entity> entities,List<BlockPos> blocks) {
                    previous.detonate(level,event,entities,blocks);
                    check(blocks.remove(SITE.above()),"no glass in affected list");
                    blocks.add(SITE);
                }
            });
            check(Explosions.explode(world,null,CENTER,6,1,null),"normal blast");
        } finally { Explosions.setHooks(previous); }
        check(world.isEmptyBlock(SITE) && world.getBlockState(SITE.above()).is(Blocks.GLASS),"selective veto");
        check(starts==3 && detonations==1,"hook duplication starts="+starts+" detonations="+detonations);
        world.removeBlock(SITE.above(),false);
        var drops=world.getEntitiesOfClass(ItemEntity.class,REGION);
        check(drops.size()==1 && drops.getFirst().getItem().is(Items.COBBLESTONE)
                && drops.getFirst().getItem().getCount()==1,"duplicate drops "+drops);
        drops.getFirst().discard();

        world.setBlockAndUpdate(SITE,Blocks.WATER.defaultBlockState());
        Explosions.explode(world,null,CENTER,5,1,null);
        check(world.getBlockState(SITE).is(Blocks.WATER),"normal vs water");
        Explosions.overload(world,SITE,2.5f);
        check(world.isEmptyBlock(SITE),"electrical vs water");
        world.setBlockAndUpdate(SITE,Blocks.STONE.defaultBlockState());
        Explosions.heat(world,SITE,10);
        check(world.getBlockState(SITE).is(Blocks.STONE),"thermal shielding");
        world.removeBlock(SITE,false);

        var tile=place("nuke");
        setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.FIRE_CHARGE,2));
        click();
        check(getMainHandItem().getCount()==2 && tile==world.getBlockEntity(SITE),"empty housing consumed fuel");
        tile.setItem(0,item("itnt",8));
        tile.setItem(1,item("uranium_238",3));
        click();
        check(getMainHandItem().getCount()==1,"fire charge balance");
        var charge=one(300,300);
        check(charge.getOwner()==null || charge.getOwner()==this,"wrong owner");
        setItemInHand(InteractionHand.MAIN_HAND,item("wrench",1));
        check(charge.interact(this,InteractionHand.MAIN_HAND,Vec3.ZERO).consumesAction()
                && !charge.isAlive() && getMainHandItem().getDamageValue()==1,"manual defuse");
        check(!charge.interact(this,InteractionHand.MAIN_HAND,Vec3.ZERO).consumesAction()
                && getMainHandItem().getDamageValue()==1,"defuse replay");
        tile=place("nuke");
        tile.setItem(0,item("itnt",3));
        tile.setItem(1,item("uranium_238",2));
        Explosions.hit(world,SITE,null,this);
        one(37,111).discard();
        place("itnt");
        Explosions.explode(world,null,CENTER,4,1,null);
        one(7,21).discard();
        place("itnt");
        setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.FLINT_AND_STEEL));
        click();
        check(getMainHandItem().getDamageValue()==1,"flint wear");
        one(60,60).discard();
        check(world.getEntitiesOfClass(ItemEntity.class,REGION).isEmpty(),"residual drops");
    }
}
