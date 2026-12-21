package ic2probe;

import com.mojang.blaze3d.platform.Window;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static ic2probe.UXProbe.commands;
import static ic2probe.UXProbe.screenshot;
import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static net.minecraft.world.InteractionHand.OFF_HAND;

/** Only run in the single-player test world verified by UXProbe. Each action uses the ordinary game mode. */
final class TerrainSurvey {
    private static final BlockPos BARREL=new BlockPos(8,79,8), TERRA=new BlockPos(10,79,8);
    private int step,delay,retries;
    private Method focus;
    private boolean focused;

    private static String key(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }
    private static String block(Minecraft mc,BlockPos pos) {
        return BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(pos).getBlock()).toString();
    }
    private static String give(String item) { return "item replace entity @a weapon.mainhand with "+item; }
    private static boolean lit(Minecraft mc,BlockPos pos) {
        var state=mc.level.getBlockState(pos);
        return state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT);
    }
    private static void click(Minecraft mc,BlockPos pos,InteractionHand hand,Direction side) {
        var target=Vec3.atCenterOf(pos).add(side.getStepX()*.5,side.getStepY()*.5,side.getStepZ()*.5);
        mc.gameMode.useItemOn(mc.player,hand,new BlockHitResult(target,side,pos,false));
    }
    private static int slot(Minecraft mc,String id) {
        var inventory=mc.player.getInventory();
        for (int i=0;i<9;i++) if (key(inventory.getItem(i)).equals(id)) return i;
        return -1;
    }

    private boolean next(Minecraft mc) {
        var p=mc.player;
        var held=p.getMainHandItem();
        String main=key(held),off=key(p.getOffhandItem());
        switch (step) {
            case 0 -> commands(mc,"time set noon","weather clear","gamemode survival @a","clear @a",
                    "fill 1 78 1 15 86 15 air","fill 1 77 1 15 77 15 smooth_stone",
                    "fill 5 78 7 12 82 7 stone_bricks","tp @a 8.5 78 11.5 180 3",
                    "setblock 8 78 8 oak_planks","setblock 8 79 8 ic2:wood_scaffold",give("ic2:barrel"));
            case 1 -> {
                if (!main.equals("ic2:barrel") || !block(mc,BARREL).equals("ic2:wood_scaffold")) return false;
                System.out.println("IC2_TERRAIN_NAME "+held.getHoverName().getString());
                click(mc,BARREL,MAIN_HAND,Direction.SOUTH);
            }
            case 2 -> {
                if (!held.isEmpty() || !block(mc,BARREL).equals("ic2:barrel")) return false;
                commands(mc,"item replace entity @a weapon.offhand with ic2:water_cell 3");
            }
            case 3,4,5 -> {
                if (!off.equals("ic2:water_cell") || p.getOffhandItem().getCount()!=6-step) return false;
                click(mc,BARREL,OFF_HAND,Direction.SOUTH);
            }
            case 6 -> {
                if (!off.equals("ic2:fluid_cell")) return false;
                commands(mc,give("minecraft:wheat"));
            }
            case 7 -> {
                if (!main.equals("minecraft:wheat")) return false;
                click(mc,BARREL,MAIN_HAND,Direction.SOUTH);
            }
            case 8 -> {
                if (!held.isEmpty()) return false;
                commands(mc,give("ic2:hops 3"));
                mc.options.keyShift.setDown(true);
            }
            case 9 -> {
                if (!main.equals("ic2:hops") || !p.isShiftKeyDown()) return false;
                click(mc,BARREL,MAIN_HAND,Direction.SOUTH);
            }
            case 10 -> {
                if (held.getCount()!=2) return false;
                mc.options.keyShift.setDown(false);
                commands(mc,"clear @a",give("ic2:treetap[minecraft:damage=4]"));
            }
            case 11 -> {
                if (!main.equals("ic2:treetap") || p.isShiftKeyDown()) return false;
                click(mc,BARREL,MAIN_HAND,Direction.SOUTH);
            }
            case 12 -> {
                if (!lit(mc,BARREL) || !held.isEmpty()) return false;
                screenshot(mc,"terrain-barrel");
                commands(mc,give("ic2:empty_mug"));
            }
            case 13 -> {
                if (!main.equals("ic2:empty_mug")) return false;
                click(mc,BARREL,MAIN_HAND,Direction.EAST);
            }
            case 14 -> {
                if (!main.equals("ic2:empty_mug")) throw new IllegalStateException("Wrong tap face");
                click(mc,BARREL,MAIN_HAND,Direction.SOUTH);
            }
            case 15 -> {
                if (!main.equals("ic2:booze_mug_beer_brew")) return false;
                var data=held.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
                if (data.getIntOr("body",-1)!=2 || data.getIntOr("alcohol",-1)!=3)
                    throw new IllegalStateException("Beer recipe "+data);
                System.out.println("IC2_TERRAIN_DRINK "+held.getHoverName().getString()+" "+data);
                screenshot(mc,"terrain-drink");
                commands(mc,"tp @a 8.5 78 11.5 180 -65");
            }
            case 16 -> {
                mc.options.keyUse.setDown(true);
                mc.gameMode.useItem(p,MAIN_HAND);
            }
            case 17 -> {
                if (!main.equals("ic2:empty_mug") || !p.hasEffect(MobEffects.MINING_FATIGUE)) return false;
                mc.options.keyUse.setDown(false);
                commands(mc,"clear @a","tp @a 8.5 78 11.5 180 3");
            }
            case 18 -> {
                if (!held.isEmpty()) return false;
                mc.gameMode.startDestroyBlock(BARREL,Direction.SOUTH);
            }
            case 19 -> {
                mc.gameMode.stopDestroyBlock();
                if (!block(mc,BARREL).equals("ic2:barrel") || lit(mc,BARREL)) return false;
                commands(mc,"tp @e[type=item] @p");
            }
            case 20 -> {
                int tap=slot(mc,"ic2:treetap");
                if (tap<0) return false;
                if (p.getInventory().getItem(tap).getDamageValue()!=4) throw new IllegalStateException("Repaired tap");
                mc.gameMode.startDestroyBlock(BARREL,Direction.SOUTH);
            }
            case 21 -> {
                mc.gameMode.stopDestroyBlock();
                if (!block(mc,BARREL).equals("ic2:wood_scaffold")) return false;
                commands(mc,"tp @e[type=item] @p");
            }
            case 22 -> {
                int slot=slot(mc,"ic2:barrel");
                if (slot<0) return false;
                p.getInventory().setSelectedSlot(slot);
            }
            case 23 -> {
                if (!main.equals("ic2:barrel")) return false;
                int packed=held.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getIntOr("ic2Brew",-1);
                if (packed!=3329) throw new IllegalStateException("Packed beer "+packed);
                System.out.println("IC2_TERRAIN_PACKED "+held.getHoverName().getString()+" "+packed);
                click(mc,BARREL,MAIN_HAND,Direction.SOUTH);
            }
            case 24 -> {
                if (!held.isEmpty() || !block(mc,BARREL).equals("ic2:barrel")) return false;
                commands(mc,"clear @a","setblock 10 78 8 stone","setblock 10 79 8 ic2:terraformer{eu:2000}",
                        give("ic2:tfbp_chilling"));
            }
            case 25 -> {
                if (!main.equals("ic2:tfbp_chilling") || !block(mc,TERRA).equals("ic2:terraformer")) return false;
                click(mc,TERRA,MAIN_HAND,Direction.SOUTH);
            }
            case 26 -> {
                if (!held.isEmpty() || !lit(mc,TERRA)) return false;
                screenshot(mc,"terrain-terraformer");
                click(mc,TERRA,MAIN_HAND,Direction.SOUTH);
            }
            case 27 -> commands(mc,"tp @e[type=item] @p");
            case 28 -> {
                if (slot(mc,"ic2:tfbp_chilling")<0) return false;
                if (p.getInventory().countItem(BuiltInRegistries.ITEM.getValue(
                        net.minecraft.resources.Identifier.parse("ic2:tfbp_chilling")))!=1)
                    throw new IllegalStateException("Duplicate blueprint");
            }
            default -> throw new IllegalStateException("Unexpected terrain step "+step);
        }
        return true;
    }

    boolean tick(Minecraft mc) throws Exception {
        if (focus==null) {
            focused=mc.isWindowActive();
            focus=Window.class.getDeclaredMethod("onFocus",boolean.class);
            focus.setAccessible(true);
        }
        try {
            if (!mc.isWindowActive()) focus.invoke(mc.getWindow(),true);
            if (delay>0) {delay--;return false;}
            if (++retries>100) throw new IllegalStateException("Terrain timeout at "+step+" "+mc.player.getMainHandItem()
                    +" "+mc.player.getOffhandItem()+" "+mc.level.getBlockState(BARREL));
            if (!next(mc)) return false;
            System.out.println("IC2_TERRAIN_STEP "+step);
            delay=step==0 ? 22 : step==16 ? 31 : 8;
            retries=0;
            return ++step>28;
        } catch (Throwable failure) {
            step=29;
            throw failure;
        } finally {
            if (step>28) {
                mc.options.keyShift.setDown(false);
                mc.options.keyUse.setDown(false);
                if (!focused) focus.invoke(mc.getWindow(),false);
            }
        }
    }
}
