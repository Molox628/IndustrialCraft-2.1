package ic2probe;

import java.util.List;
import ic2.port.energy.EnergizedItem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.FirstPersonHandsAndItems;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import static ic2probe.UXProbe.commands;
import static ic2probe.UXProbe.screenshot;

/** Real client poses and menus in the marked single-player test world only. */
final class HandsProbe {
    private record Pair(String frame,String main,String off) {}
    private static final List<Pair> PAIRS=List.of(
            new Pair("hammer","ic2:forge_hammer","ic2:cutter"),
            new Pair("wrench","ic2:wrench","ic2:wrench_new"),
            new Pair("sprayer","ic2:foam_sprayer[custom_data={ic2Tank:8000}]","ic2:wind_meter[custom_data={ic2Charge:10000}]"),
            new Pair("saber","ic2:nano_saber[custom_data={active:1b,ic2Charge:160000}]","ic2:coolant_cell"),
            new Pair("box-main","ic2:tool_box","ic2:tool_box"),
            new Pair("box-off","minecraft:air","ic2:tool_box"));
    private static final String OPEN="ic2:item/tool_box_open", CLOSED="ic2:item/tool_box";
    private int frame,delay,retries;
    private CameraType saved;
    private boolean preparing=true;

    private static String id(ItemStack s) { return BuiltInRegistries.ITEM.getKey(s.getItem()).toString(); }

    private static ItemStack item(String path) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("ic2",path)).orElseThrow());
    }

    private static void instant(FirstPersonHandsAndItems state, LocalPlayer player,
                                ItemStack visible, ItemStack held, boolean expected) throws ReflectiveOperationException {
        var previous=visible.copy();
        var current=held.copy();
        var test=FirstPersonHandsAndItems.class.getDeclaredMethod("shouldInstantlyReplaceVisibleItem",
                ItemStack.class,ItemStack.class,LocalPlayer.class);
        test.setAccessible(true);
        if ((boolean)test.invoke(state,visible,held,player)!=expected)
            throw new AssertionError("Unexpected hand animation "+id(visible)+" to "+id(held)+", expected instant="+expected);
        if (!ItemStack.matches(visible,previous) || !ItemStack.matches(held,current))
            throw new AssertionError("Animation mutated the item");
    }

    // Exercise the client's own equip predicate and use animation without replacing the live player's stacks.
    private static void animations(LocalPlayer player) throws ReflectiveOperationException {
        var state=new FirstPersonHandsAndItems();
        var saber=player.getMainHandItem();
        var previous=saber.copy();
        if (!EnergizedItem.consume(previous,64)) throw new AssertionError("Uncharged saber");
        instant(state,player,previous,saber,true);
        instant(state,player,saber,previous,true);
        CustomData.update(DataComponents.CUSTOM_DATA,previous,data -> data.putBoolean("active",false));
        instant(state,player,previous,saber,false);
        var drill=item("drill");
        var flat=drill.copy();
        EnergizedItem.addCraftingCharge(drill,30000);
        instant(state,player,flat,drill,true);
        instant(state,player,drill,flat,true);
        instant(state,player,drill,saber,false);
        var battery=item("re_battery");
        EnergizedItem.addCraftingCharge(battery,10000);
        var spent=battery.copy();
        EnergizedItem.consume(spent,8500);
        instant(state,player,battery,spent,true);
        var stick=new ItemStack(Items.STICK);
        var updated=stick.copy();
        CustomData.update(DataComponents.CUSTOM_DATA,updated,data -> data.putInt("ic2Charge",500));
        instant(state,player,stick,updated,false);
        instant(state,player,new ItemStack(Items.DIAMOND),stick,false);
        for (InteractionHand hand : InteractionHand.values()) {
            var height=FirstPersonHandsAndItems.class.getDeclaredField(
                    hand==InteractionHand.MAIN_HAND ? "mainHandHeight" : "offHandHeight");
            height.setAccessible(true);
            height.setFloat(state,1f);
            state.itemUsed(hand);
            if(height.getFloat(state)!=0f) throw new AssertionError("Use animation lost in "+hand);
        }
        System.out.println("IC2_HAND_SWAP_PASS 9 equip cases, 2 use animations");
    }

    private static void model(Minecraft mc, ItemStack stack, ItemDisplayContext view, String expected) {
        model(mc,stack,view,expected,mc.player);
    }

    private static void model(Minecraft mc, ItemStack stack, ItemDisplayContext view, String expected,
                              net.minecraft.world.entity.LivingEntity owner) {
        var state=new ItemStackRenderState();
        mc.getItemModelResolver().updateForLiving(state,stack,view,owner);
        var material=state.pickParticleMaterial(RandomSource.create(1L));
        var actual=material==null ? "missing" : material.sprite().contents().name().toString();
        if (expected.equals("ic2:item/nano_saber_active") && (material==null || !material.sprite().contents().isAnimated()))
            throw new AssertionError("No animated blade in "+view);
        if (!expected.equals(actual)) throw new AssertionError(id(stack)+" "+view+" expected "+expected+" saw "+actual);
    }

    private static void toolbox(Minecraft mc, boolean off, boolean opened) {
        var p=mc.player;
        var anchor=p.getItemInHand(off ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        var spare=p.getInventory().getItem(4);
        if (spare==anchor || !id(spare).equals("ic2:tool_box")) throw new AssertionError("Missing independent toolbox");
        var before=anchor.copy();
        var handLeft=(p.getMainArm()==HumanoidArm.LEFT)!=off;
        var bystander=new net.minecraft.world.entity.decoration.ArmorStand(mc.level,0,0,0);
        // The unspawned stand is only a rendering context. updateForLiving seeds its model from the entity ID.
        bystander.setId(Integer.MAX_VALUE);
        for(var view:HandPoses.VIEWS) {
            boolean active=handLeft==view.leftHand();
            model(mc,anchor,view,active && opened ? OPEN:CLOSED);
            model(mc,spare,view,CLOSED);
            model(mc,anchor.copy(),view,CLOSED,bystander);
            if(!off) model(mc,p.getOffhandItem(),view,CLOSED);
        }
        model(mc,anchor,ItemDisplayContext.GUI,opened?OPEN:CLOSED);
        model(mc,spare,ItemDisplayContext.GUI,CLOSED);
        model(mc,anchor.copy(),ItemDisplayContext.GUI,CLOSED);
        if(!off) model(mc,p.getOffhandItem(),ItemDisplayContext.GUI,CLOSED);
        model(mc,anchor,ItemDisplayContext.GROUND,CLOSED);
        if (!ItemStack.matches(before,anchor)) throw new AssertionError("Toolbox rendering mutated the source item");
        chargerHints(mc,opened);
    }

    private static void chargerHints(Minecraft mc,boolean opened) {
        String hint=Component.translatable("ic2.charger.boxable").getString();
        if(hint.equals("ic2.charger.boxable")) throw new AssertionError("Missing toolbox hint locale");
        for(String name:List.of("charging_re_battery","advanced_charging_re_battery",
                "charging_energy_crystal","charging_lapotron_crystal")) {
            for(int mode:new int[]{0,1,2}) {
                var charger=item(name);
                CustomData.update(DataComponents.CUSTOM_DATA,charger,tag -> tag.putInt("ic2Mode",mode));
                var lines=Screen.getTooltipFromItem(mc,charger).stream().filter(line -> line.getString().equals(hint)).toList();
                if(lines.size()!=(opened?1:0)) throw new AssertionError("Toolbox hint count "+name+" mode "+mode+" "+lines);
                if(opened) {
                    boolean accepted=mc.player.containerMenu.slots.get(0).mayPlace(charger);
                    var color=TextColor.fromLegacyFormat(accepted?ChatFormatting.GREEN:ChatFormatting.RED);
                    if(accepted!=(mode==1) || !color.equals(lines.get(0).getStyle().getColor()))
                        throw new AssertionError("Wrong toolbox hint "+name+" mode "+mode+" "+lines);
                }
            }
        }
        if(Screen.getTooltipFromItem(mc,item("re_battery")).stream().anyMatch(line -> line.getString().equals(hint)))
            throw new AssertionError("Unexpected hint on ordinary battery");
    }

    private static void prepare(Minecraft mc,Pair pair,boolean front,boolean box) {
        mc.options.setCameraType(front ? CameraType.THIRD_PERSON_FRONT:CameraType.FIRST_PERSON);
        commands(mc,"clear @a","gamemode survival @a","time set day","weather clear","fill 2 78 2 14 95 14 air",
                "fill 2 77 2 14 77 14 stone","fill 3 78 3 13 83 3 white_concrete",
                "tp @a 8.5 78 8.5 "+(front?"0":"180")+" 0",
                "item replace entity @a weapon.mainhand with "+pair.main,
                "item replace entity @a weapon.offhand with "+pair.off,
                "item replace entity @a hotbar.4 with "+(box?"ic2:tool_box":"air"));
    }

    boolean tick(Minecraft mc) throws ReflectiveOperationException {
        if (delay-->0) return false;
        if (++retries>140) throw new AssertionError("Hands timed out at "+frame+" screen "+mc.gui.screen());
        if (saved==null) saved=mc.options.getCameraType();
        if (frame==PAIRS.size()*2) {
            if (mc.gui.screen()!=null) return false;
            toolbox(mc,true,false);
            mc.options.setCameraType(saved);
            System.out.println("IC2_HANDS_PASS 12 frames, first person, third person, equipped and spare boxes");
            return true;
        }
        var pair=PAIRS.get(frame/2);
        boolean odd=frame%2!=0, box=frame>=8, off=frame>=10;
        var p=mc.player;
        if(preparing) {
            if(mc.gui.screen()!=null) return false;
            if(box && odd) {
                mc.gameMode.useItem(p,off ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
            } else {
                if(frame==10) toolbox(mc,false,false);
                prepare(mc,pair,!box && odd,box);
            }
            preparing=false;
            retries=0;
            delay=frame==0?24:frame==6 || frame==7?32:16;
            return false;
        }
        if (!pair.main.split("\\[",2)[0].equals(id(p.getMainHandItem())) ||
                !pair.off.split("\\[",2)[0].equals(id(p.getOffhandItem()))) return false;
        if ((mc.gui.screen()!=null)!=(box && odd)) return false;
        if (box) toolbox(mc,off,odd);
        if (frame==6 || frame==7) {
            for (var view : HandPoses.VIEWS) model(mc,p.getMainHandItem(),view,"ic2:item/nano_saber_active");
            if(frame==6) animations(p);
        }
        String suffix=box ? odd?"-open":"" : odd?"-third":"-first";
        screenshot(mc,"hands-"+pair.frame+suffix);
        if (box && odd) p.closeContainer();
        frame++;
        delay=5;
        preparing=true;
        return false;
    }
}
