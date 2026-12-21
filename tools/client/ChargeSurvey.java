package ic2probe;

import ic2.port.devices.PrimedCharge;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import static ic2probe.UXProbe.commands;
import static ic2probe.UXProbe.screenshot;
import static net.minecraft.world.InteractionHand.MAIN_HAND;

/** Check the rendering state, player-initiated break and single-use disarming through real packets. */
final class ChargeSurvey {
    private static final BlockPos SITE=new BlockPos(8,78,8);
    private static final AABB REGION=new AABB(SITE).inflate(6);
    private final ArrayList<String> trace=new ArrayList<>(List.of("step\tblock\tentity\tfuse\theight\thand\tdamage\tEU"));
    private int step,delay,retry;
    private int initial;
    private double startHeight;
    private static String give(String id) { return "item replace entity @a weapon.mainhand with "+id; }

    boolean tick(Minecraft mc) throws Exception {
        if(delay>0) { delay--; return false; }
        var player=mc.player;
        var world=mc.level;
        var hand=player.getMainHandItem();
        String id=BuiltInRegistries.ITEM.getKey(hand.getItem()).toString();
        var data=hand.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        int charge=data.getIntOr("ic2Charge",0);
        var state=world.getBlockState(SITE);
        String block=BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        var active=world.getEntitiesOfClass(PrimedCharge.class,REGION);
        if(active.size()>1) throw new AssertionError("Duplicated explosive "+active);
        var entity=active.isEmpty()?null:active.getFirst();
        var model=entity==null ? "-" : BuiltInRegistries.BLOCK.getKey(entity.getBlockState().getBlock()).toString();
        int fuse=entity==null?-1:entity.getFuse();
        String row=step+"\t"+block+"\t"+model+"\t"+fuse+"\t"+(entity==null?0:entity.getY())
                +"\t"+id+"\t"+hand.getDamageValue()+"\t"+charge;
        if(++retry>95) throw new AssertionError("Timed out at "+row);
        switch(step) {
            case 0 -> commands(mc,"time set noon","weather clear","clear @a","gamemode survival @a",
                    "fill 1 78 1 15 85 15 air","fill 1 77 1 15 77 15 smooth_stone",
                    "fill 4 78 6 12 82 6 stone_bricks","tp @a 8.5 78 11 180 15",
                    "setblock 8 78 8 ic2:itnt");
            case 1 -> {
                if(!block.equals("ic2:itnt") || player.isCreative() || !hand.isEmpty()) return false;
                screenshot(mc,"charges-itnt");
            }
            case 2 -> mc.gameMode.startDestroyBlock(SITE,Direction.SOUTH);
            case 3 -> {
                if(!state.isAir() || !model.equals("ic2:itnt") || fuse>60 || fuse<20) return false;
                initial=fuse;
                startHeight=entity.getY();
                screenshot(mc,"charges-flight");
            }
            case 4 -> {
                if(entity==null || fuse>=initial || Math.abs(entity.getY()-startHeight)<.01) return false;
                if(!world.getEntitiesOfClass(ItemEntity.class,REGION).isEmpty()) throw new AssertionError("extra ITNT loot");
                commands(mc,"kill @e[type=ic2:itnt]","setblock 8 78 8 ic2:nuke",
                        "item replace block 8 78 8 container.0 with ic2:itnt 8",give("minecraft:flint_and_steel"));
            }
            case 5 -> {
                if(entity!=null || !id.equals("minecraft:flint_and_steel") || !block.equals("ic2:nuke")) return false;
                mc.gameMode.useItemOn(player,MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(SITE).add(0,0,.5),
                        Direction.SOUTH,SITE,false));
            }
            case 6 -> {
                if(!state.isAir() || !model.equals("ic2:nuke") || hand.getDamageValue()!=1 || fuse<240 || fuse>300)
                    return false;
                screenshot(mc,"charges-nuke");
                commands(mc,give("ic2:electric_wrench[custom_data={ic2Charge:99}]"));
            }
            case 7 -> {
                if(charge!=99 || !id.equals("ic2:electric_wrench") || entity==null) return false;
                mc.gameMode.interact(player,entity,new EntityHitResult(entity),MAIN_HAND);
            }
            case 8 -> {
                if(entity==null || charge!=99) throw new AssertionError("Undercharged wrench "+row);
                commands(mc,give("ic2:electric_wrench[custom_data={ic2Charge:100}]"));
            }
            case 9 -> {
                if(charge!=100 || entity==null) return false;
                mc.gameMode.interact(player,entity,new EntityHitResult(entity),MAIN_HAND);
            }
            case 10 -> {
                if(entity!=null || !state.isAir() || charge!=0 || !id.equals("ic2:electric_wrench")) return false;
                for(int i=0;i<player.getInventory().getContainerSize();i++) {
                    var stack=player.getInventory().getItem(i);
                    var key=BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                    if(key.equals("ic2:nuke") || key.equals("ic2:itnt")) throw new AssertionError("extra item "+key);
                }
                if(!world.getEntitiesOfClass(ItemEntity.class,REGION).isEmpty()) throw new AssertionError("defuse loot");
                screenshot(mc,"charges-defused");
            }
            default -> throw new AssertionError(step);
        }
        trace.add(row);
        System.out.println("IC2_CHARGE_STEP "+row);
        retry=0;
        delay=step==0?23:step==2?3:step==3?12:9;
        if(++step<11) return false;
        java.nio.file.Files.write(mc.gameDirectory.toPath().resolve("charges.tsv"),trace);
        System.out.println("IC2_CHARGE_PASS");
        return true;
    }
}
