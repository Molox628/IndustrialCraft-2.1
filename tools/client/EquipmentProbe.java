package ic2probe;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.component.ItemLore;
import ic2.port.energy.EnergizedItem;
import ic2.port.equipment.Controls;
import ic2.port.equipment.JetpackAttachment;
import ic2.port.equipment.Wearables;
import ic2.port.materials.Radiation;
import net.minecraft.client.gui.Hud;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import static ic2probe.UXProbe.commands;
import static ic2probe.UXProbe.screenshot;

/**
 * Entered by UXProbe only in the marked disposable single-player world. KeyMapping goes through
 * EquipmentClient and the actual client/server protocol. No audio device or volume is changed.
 */
final class EquipmentProbe {
    private final List<SoundInstance> sounds=new ArrayList<>();
    private final List<KeyMapping> held=new ArrayList<>();
    private final StringBuilder report=new StringBuilder("frame\tpoints\tvanilla\thud\tchest\tstored\thover\n");
    private final SoundEventListener listener=(instance,event,range,loaded)->{
        if (!instance.getIdentifier().getNamespace().equals("ic2")) return;
        sounds.add(instance);
        System.out.println("IC2_EQUIPMENT_SOUND "+instance.getIdentifier()+" loop="+instance.isLooping()+" loaded="+loaded);
    };
    private int step,delay,retries,release;
    private CameraType camera;
    private Method focus;
    private boolean focused, blur;
    private InputConstants.Key originalHud;
    private static final InputConstants.Key REBOUND = InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_F15);
    private int baseline;
    private float healthAfterSeal;

    private static void check(boolean ok,String name) {
        if (!ok) throw new IllegalStateException("Equipment "+name);
    }

    private long heard(String path) {
        return sounds.stream().filter(s->s.getIdentifier().getPath().startsWith("tools/"+path)).count();
    }

    private void stopped(Minecraft mc,String path) {
        for (var instance : sounds) {
            if (!instance.getIdentifier().getPath().startsWith("tools/"+path) || !instance.isLooping()) continue;
            if (instance instanceof TickableSoundInstance voice && voice.isStopped()) continue;
            check(!mc.getSoundManager().isActive(instance),"loop still running "+path);
        }
    }

    private static void enchantments(Minecraft mc, ItemStack stack, boolean silk) {
        var registry=mc.level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        var fortune=registry.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.FORTUNE);
        var touch=registry.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH);
        check(stack.getEnchantments().getLevel(fortune)==3 && stack.getEnchantments().getLevel(touch)==(silk?1:0)
                && EnergizedItem.charge(stack)==1300,"iridium mode "+stack.getEnchantments());
    }

    private static String id(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }
    private static CompoundTag tag(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
    }
    private static String give(String slot,String item) {
        return "item replace entity @a "+slot+" with "+item;
    }

    private static void suit(Minecraft mc,String name,int charge) {
        String tag="custom_data={ic2Charge:"+charge+",HudMode:1}";
        String dye=name.equals("quantum") ? "dyed_color=11608357," : "";
        commands(mc,give("armor.head","ic2:"+name+"_helmet["+tag+"]"),
                give("armor.chest","ic2:"+name+"_chestplate["+dye+tag+"]"),
                give("armor.legs","ic2:"+name+"_leggings["+tag+"]"),
                give("armor.feet","ic2:"+name+"_boots["+tag+"]"));
    }

    private static KeyMapping key(Minecraft mc,String name) {
        if (name.equals("jump")) return mc.options.keyJump;
        if (name.equals("forward")) return mc.options.keyUp;
        if (name.equals("sprint")) return mc.options.keySprint;
        for (KeyMapping mapping : mc.options.keyMappings)
            if (mapping.getName().equals("key.ic2."+name)) return mapping;
        throw new IllegalStateException("Unregistered key "+name);
    }
    private void press(Minecraft mc,int ticks,String... names) {
        release();
        for (String name : names) {
            var mapping=key(mc,name);
            mapping.setDown(true);
            held.add(mapping);
        }
        release=ticks;
    }
    private void release() {
        for (var mapping : held) mapping.setDown(false);
        held.clear();
        release=0;
    }
    private void restoreHud(Minecraft mc) {
        if (originalHud == null) return;
        KeyMapping.set(REBOUND,false);
        key(mc,"hud").setKey(originalHud);
        KeyMapping.resetMapping();
        originalHud=null;
    }

    private static void attachmentTooltip(Minecraft mc,ItemStack chest) {
        var attached=Component.translatable("ic2.jetpackAttached");
        for (boolean old : new boolean[]{false,true}) {
            var probe=chest.copy();
            if (old) probe.set(DataComponents.LORE,ItemLore.EMPTY.withLineAdded(attached));
            var lines=Screen.getTooltipFromItem(mc,probe);
            check(lines.stream().filter(t->t.getString().equals(attached.getString())).count()==1,
                    "missing or duplicated attachment tooltip "+lines);
            check(lines.stream().anyMatch(t->t.getString().equals("15 k/30 k EU")),
                    "missing battery reading "+lines);
        }
    }

    private void finish(Minecraft mc) throws Exception {
        release();
        restoreHud(mc);
        mc.getSoundManager().removeListener(listener);
        if (camera!=null) mc.options.setCameraType(camera);
        if (focus!=null) focus.invoke(mc.getWindow(),focused);
        Files.writeString(Path.of("equipment-observed.tsv"),report);
    }

    private void capture(Minecraft mc,String frame,int expected) {
        var player=mc.player;
        int points=Wearables.displayedArmor(player);
        if (expected>=0) check(points==expected,frame+" expected "+expected+" points, got "+points);
        var chest=player.getItemBySlot(EquipmentSlot.CHEST);
        report.append(frame).append('\t').append(points).append('\t').append(player.getArmorValue())
                .append('\t').append(tag(player.getItemBySlot(EquipmentSlot.HEAD)).getIntOr("HudMode",0))
                .append('\t').append(id(chest)).append('\t').append(tag(chest).getIntOr("ic2Tank",EnergizedItem.charge(chest)))
                .append('\t').append(tag(chest).getBooleanOr("hoverMode",false)).append('\n');
        screenshot(mc,"equipment-"+frame);
    }

    boolean tick(Minecraft mc) throws Exception {
        try {
            if (step==0) {
                camera=mc.options.getCameraType();
                focused=mc.isWindowActive();
                // Window.onFocus updates the game's focus flag only. Do not change OS focus.
                focus=Window.class.getDeclaredMethod("onFocus",boolean.class);
                focus.setAccessible(true);
                mc.getSoundManager().addListener(listener);
            }
            if (mc.isWindowActive()==blur) focus.invoke(mc.getWindow(),!blur);
            if (release>0 && --release==0) release();
            if (delay>0) { delay--; return false; }
            if (++retries>120) throw new IllegalStateException("Timeout at equipment step "+step);
            if (!advance(mc)) return false;
            System.out.println("IC2_EQUIPMENT_STEP "+step);
            retries=0;
            if (step++==74) {
                finish(mc);
                System.out.println("IC2_EQUIPMENT_PASS masks, armor, attachment, HUD, night vision, hover, sound events, remapping, focus, quantum motion, passive charging, radiation and hazmat");
                return true;
            }
            return false;
        } catch (Throwable error) {
            finish(mc);
            throw error;
        }
    }

    private boolean advance(Minecraft mc) throws Exception {
        var player=mc.player;
        var head=player.getItemBySlot(EquipmentSlot.HEAD);
        var chest=player.getItemBySlot(EquipmentSlot.CHEST);
        var hand=player.getMainHandItem();
        int hud=tag(head).getIntOr("HudMode",0);
        int pause=9;
        switch (step) {
            case 0 -> {
                for (String name : List.of("alt","boost","side_inventory","mode","hud")) key(mc,name);
                commands(mc,"time set day","weather clear","gamemode survival @a","clear @a","effect clear @a",
                        "fill 2 78 2 14 95 14 air","fill 2 77 2 14 77 14 stone",
                        "fill 3 78 3 13 83 3 white_concrete","tp @a 8.5 78 8.5 180 0");
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                suit(mc,"nano",4999);
                pause=18;
            }
            case 1,2,3,4 -> {
                int expected=switch(step) { case 1->4999; case 2->5000; case 3->19999; default->20000; };
                for (var slot : List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET))
                    if (EnergizedItem.charge(player.getItemBySlot(slot))!=expected) return false;
                check(player.getArmorValue()==20,"missing physical armor");
                check(player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS)==8,
                        "missing armor toughness");
                capture(mc,switch(step) {case 1->"nano-low";case 2->"nano";case 3->"quantum-low";default->"quantum";},
                        step==2 ? 18 : step==4 ? 22 : 0);
                if (step==4) commands(mc,"clear @a",give("armor.chest","minecraft:diamond_chestplate"));
                else suit(mc,step==1 ? "nano":"quantum",step==1 ? 5000 : step==2 ? 19999 : 20000);
            }
            case 5 -> {
                if (!id(chest).equals("minecraft:diamond_chestplate") || !head.isEmpty()) return false;
                check(JetpackAttachment.cell(chest)==null,"ordinary chest has a jetpack");
                capture(mc,"diamond",8);
                commands(mc,give("armor.chest","minecraft:diamond_chestplate[custom_data={hasIC2Jetpack:1b,ic2Charge:15000}]"));
            }
            case 6 -> {
                if (JetpackAttachment.cell(chest)==null || EnergizedItem.charge(chest)!=15000) return false;
                capture(mc,"attached",8);
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                commands(mc,give("armor.head","ic2:nano_helmet[custom_data={ic2Charge:750000}]"),
                        give("armor.chest","ic2:cf_pack[custom_data={ic2Tank:40000}]"),
                        give("weapon.mainhand","ic2:mining_laser[custom_data={ic2Charge:150000,ic2Mode:2}]"),
                        give("weapon.offhand","ic2:water_cell"));
            }
            case 7 -> {
                if (!id(chest).equals("ic2:cf_pack") || !id(hand).equals("ic2:mining_laser") || hud!=0) return false;
                press(mc,2,"alt","hud");
                pause=13;
            }
            case 8,9,10,11 -> {
                if (hud!=(step-7)%4) return false;
                capture(mc,switch(step) {case 8->"basic";case 9->"extended";case 10->"advanced";default->"disabled";},3);
                if (step==9) commands(mc,give("weapon.mainhand","ic2:forge_hammer[damage=9]"),give("weapon.offhand","ic2:overclocker_upgrade"));
                if (step==11) press(mc,2,"alt","mode"); else press(mc,2,"alt","hud");
                pause=13;
            }
            case 12 -> {
                if (tag(head).getIntOr("ic2Mode",0)!=1 || !player.hasEffect(MobEffects.BLINDNESS)) return false;
                commands(mc,"fill 2 77 2 14 84 14 black_concrete hollow");
                pause=18;
            }
            case 13 -> {
                if (!player.hasEffect(MobEffects.NIGHT_VISION) || player.hasEffect(MobEffects.BLINDNESS)) return false;
                check(EnergizedItem.charge(head)<750000,"night vision cost");
                commands(mc,"fill 2 78 2 14 95 14 air","clear @a","effect clear @a",
                        give("armor.head","ic2:nano_helmet[custom_data={ic2Charge:750000,HudMode:1}]"),
                        give("armor.chest","minecraft:diamond_chestplate[custom_data={hasIC2Jetpack:1b,ic2Charge:15000}]"),
                        "tp @a 8.5 90 8.5 180 20");
                pause=2;
            }
            case 14 -> {
                if (player.onGround() || player.getY()<82 || JetpackAttachment.cell(chest)==null) return false;
                press(mc,3,"mode","jump");
                pause=12;
            }
            case 15 -> {
                if (!tag(chest).getBooleanOr("hoverMode",false) || EnergizedItem.charge(chest)>=15000) return false;
                check(heard("jetpack/jetpack_loop")>0,"jetpack loop missing");
                capture(mc,"hover",11);
                commands(mc,"tp @a 8.5 78 8.5 180 0",give("weapon.mainhand","ic2:chainsaw[custom_data={ic2Charge:30000}]"));
                pause=14;
            }
            case 16 -> {
                if (tag(chest).getBooleanOr("hoverMode",false) || !player.onGround() || heard("chainsaw/chainsaw_idle")==0) return false;
                stopped(mc,"jetpack/");
                press(mc,4,"mode");
                pause=1;
            }
            case 17 -> {
                check(Controls.mode(player),"M key lost");
                mc.gameMode.useItem(player,InteractionHand.MAIN_HAND);
            }
            case 18 -> {
                if (tag(hand).getIntOr("ic2Mode",0)!=1) return false;
                commands(mc,give("weapon.mainhand","ic2:nano_saber[custom_data={ic2Charge:80000}]"));
            }
            case 19 -> {
                if (!id(hand).equals("ic2:nano_saber") || heard("chainsaw/chainsaw_stop")==0) return false;
                stopped(mc,"chainsaw/");
                mc.gameMode.useItem(player,InteractionHand.MAIN_HAND);
            }
            case 20 -> {
                if (heard("nanosabre/nanosabre_idle")==0 || heard("nanosabre/nanosabre_powerup")==0) return false;
                player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
            }
            case 21 -> {
                if (heard("nanosabre/nanosabre_swing")==0) return false;
                commands(mc,give("weapon.mainhand","ic2:remote"));
            }
            case 22 -> {
                if (!id(hand).equals("ic2:remote")) return false;
                stopped(mc,"nanosabre/");
                mc.gameMode.useItem(player,InteractionHand.MAIN_HAND);
            }
            case 23 -> {
                if (heard("dynamiteomote")==0) return false;
                commands(mc,give("weapon.mainhand","ic2:iodine_tablet"),"effect give @a ic2:radiation 12 0 true");
            }
            case 24 -> {
                if (!id(hand).equals("ic2:iodine_tablet")) return false;
                mc.gameMode.useItem(player,InteractionHand.MAIN_HAND);
            }
            case 25 -> {
                if (!hand.isEmpty() || heard("eat")==0) return false;
                commands(mc,"effect clear @a","effect give @a minecraft:hunger 4 255 true",give("weapon.mainhand","ic2:filled_tin_can"));
                pause=22;
            }
            case 26 -> {
                if (!id(hand).equals("ic2:filled_tin_can") || !player.getFoodData().needsFood()) return false;
                mc.gameMode.useItem(player,InteractionHand.MAIN_HAND);
            }
            case 27 -> {
                if (heard("eat")<2 || id(hand).equals("ic2:filled_tin_can")) return false;
                check(heard("eat")==2 && heard("dynamiteomote")==1 && heard("chainsaw/chainsaw_stop")==1
                        && heard("nanosabre/nanosabre_powerup")==1 && heard("nanosabre/nanosabre_swing")==1,
                        "duplicate one-shot sound");
                commands(mc,"effect clear @a","effect give @a saturation 1 10 true","time set noon",
                        give("armor.head","ic2:nano_helmet[custom_data={ic2Charge:750000,HudMode:3}]"),
                        give("armor.chest","minecraft:diamond_chestplate[custom_data={hasIC2Jetpack:1b,ic2Charge:15000}]"),
                        give("weapon.mainhand","ic2:foam_sprayer[custom_data={ic2Foam:17,ic2FoamRemainder:42,ic2Single:1b}]"));
            }
            case 28 -> {
                if (EnergizedItem.charge(chest)!=15000 || hud!=3 || !id(hand).equals("ic2:foam_sprayer")) return false;
                attachmentTooltip(mc,chest);
                check(Screen.getTooltipFromItem(mc,hand).stream().anyMatch(t->t.getString().contains("1742")),
                        "partial mB not included");
                capture(mc,"sprayer",11);
                var mapping=key(mc,"hud");
                originalHud=InputConstants.getKey(mapping.saveString());
                mapping.setKey(REBOUND);
                KeyMapping.resetMapping();
                KeyMapping.set(originalHud,true);
                pause=1;
            }
            case 29 -> {
                check(!Controls.hud(player),"old key still used after rebinding");
                KeyMapping.set(originalHud,false);
                press(mc,8,"alt","side_inventory");
                KeyMapping.set(REBOUND,true);
                pause=2;
            }
            case 30 -> {
                if (hud!=0) return false;
                check(Controls.hud(player) && Controls.sideInventory(player),"rebound HUD or side inventory bit lost");
                check(tag(head).getIntOr("toggleTimer",0)>0,"helmet has no item timer");
                commands(mc,give("armor.head","ic2:quantum_helmet[custom_data={ic2Charge:200000,HudMode:2}]"));
                pause=4;
            }
            case 31 -> {
                if (!id(head).equals("ic2:quantum_helmet") || hud!=3) return false;
                restoreHud(mc);
                release();
                pause=12;
            }
            case 32 -> {
                blur=true; focus.invoke(mc.getWindow(),false);
                press(mc,6,"alt","mode");
                pause=3;
            }
            case 33 -> {
                check(!Controls.alt(player) && !Controls.mode(player) && tag(head).getIntOr("ic2Mode",0)==0,
                        "input while unfocused");
                release();
                blur=false;
                commands(mc,"clear @a","effect clear @a","tp @a 8.5 78 8.5 180 0",
                        "fill -2 77 -24 42 77 15 stone",
                        give("armor.feet","ic2:quantum_boots[custom_data={ic2Charge:10000}]"));
                pause=12;
            }
            case 34 -> {
                if (!player.onGround() || EnergizedItem.charge(player.getItemBySlot(EquipmentSlot.FEET))!=10000) return false;
                press(mc,8,"jump","boost");
                pause=6;
            }
            case 35 -> {
                var boots=player.getItemBySlot(EquipmentSlot.FEET);
                check(EnergizedItem.charge(boots)==6000 && player.getY()>79.6,
                        "boost jump charge="+EnergizedItem.charge(boots)+" height="+player.getY());
                release();
                commands(mc,"clear @a","tp @a 8.5 78 8.5 180 0","effect give @a saturation 1 10 true",
                        give("armor.legs","ic2:quantum_leggings[custom_data={ic2Charge:10000}]"));
                pause=14;
            }
            case 36 -> {
                if (!player.onGround() || EnergizedItem.charge(player.getItemBySlot(EquipmentSlot.LEGS))!=10000) return false;
                press(mc,18,"forward","sprint");
                pause=22;
            }
            case 37 -> {
                var legs=player.getItemBySlot(EquipmentSlot.LEGS);
                check(EnergizedItem.charge(legs)<=9000 && player.getZ()<4,
                        "boost sprint charge="+EnergizedItem.charge(legs)+" z="+player.getZ());
                commands(mc,"clear @a","tp @a 8.5 78 8.5 180 0",give("armor.head","ic2:solar_helmet"),
                        give("armor.chest","ic2:batpack"));
                pause=15;
            }
            case 38 -> {
                if (!id(chest).equals("ic2:batpack") || EnergizedItem.charge(chest)<=0) return false;
                commands(mc,give("armor.head","air"),give("armor.feet","ic2:static_boots"));
            }
            case 39 -> {
                if (!head.isEmpty() || !id(player.getItemBySlot(EquipmentSlot.FEET)).equals("ic2:static_boots")) return false;
                baseline=EnergizedItem.charge(chest);
                commands(mc,"tp @a 14.5 78 8.5 180 0");
            }
            case 40 -> {
                check(EnergizedItem.charge(chest)==baseline+1,"static boots did not charge after six blocks");
                commands(mc,"tp @a 24.5 78 8.5 180 0");
            }
            case 41 -> {
                check(EnergizedItem.charge(chest)==baseline+3,"static boots did not charge after ten blocks");
                commands(mc,"clear @a","tp @a 8.5 78 8.5 180 0");
            }
            case 42 -> {
                commands(mc,"clear @a","effect clear @a","effect give @a instant_health 1 3 true",
                        "fill 3 78 3 13 83 3 white_concrete","tp @a 8.5 78 8.5 0 0",
                        give("armor.head","ic2:hazmat_helmet"),give("armor.chest","ic2:hazmat_chestplate"),
                        give("armor.legs","ic2:hazmat_leggings"),give("armor.feet","ic2:rubber_boots"),
                        give("weapon.mainhand","ic2:uranium_235 16"));
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                pause=16;
            }
            case 43 -> {
                if (!id(head).equals("ic2:hazmat_helmet") || !id(hand).equals("ic2:uranium_235")) return false;
                check(!player.hasEffect(Radiation.effect()),"hazmat did not protect");
                var warning=Component.translatable("ic2.hud.radioactive").getString();
                check(!warning.equals("ic2.hud.radioactive") && Screen.getTooltipFromItem(mc,hand).stream()
                        .anyMatch(t->t.getString().equals(warning)),"radioactivity warning missing");
                check(Hud.getMobEffectSprite(Radiation.effect()).equals(Hud.getMobEffectSprite(MobEffects.POISON)),
                        "radiation sprite");
                capture(mc,"shielded",4);
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                commands(mc,give("armor.head","ic2:quantum_helmet[custom_data={ic2Charge:1250000,HudMode:2}]"),
                        "tp @a 8.5 78 8.5 180 0");
                pause=12;
            }
            case 44 -> {
                if (!id(head).equals("ic2:quantum_helmet")) return false;
                check(!player.hasEffect(Radiation.effect()) && EnergizedItem.charge(head)==1250000,
                        "sealed mixed suit spent energy");
                capture(mc,"mixed",6);
                commands(mc,"gamerule minecraft:natural_health_regeneration false",give("armor.head","air"));
                pause=13;
            }
            case 45 -> {
                var exposure=player.getEffect(Radiation.effect());
                if (exposure==null || !head.isEmpty()) return false;
                check(exposure.getDuration()>2960 && exposure.getAmplifier()==100,
                        "uranium exposure "+exposure);
                check(player.getHealth()<player.getMaxHealth() || chest.getDamageValue()>0,"no radiation damage");
                capture(mc,"exposed",3);
                commands(mc,give("armor.head","ic2:hazmat_helmet"));
                pause=12;
            }
            case 46 -> {
                var exposure=player.getEffect(Radiation.effect());
                if (exposure==null || !id(head).equals("ic2:hazmat_helmet")) return false;
                check(exposure.getDuration()<3000,"exposure still refreshed after sealing");
                baseline=chest.getDamageValue();
                healthAfterSeal=player.getHealth();
                pause=16;
            }
            case 47 -> {
                check(player.hasEffect(Radiation.effect()) && chest.getDamageValue()==baseline,
                        "shielded radiation still wears armour");
                check(player.getHealth()<healthAfterSeal,"existing effect stopped inflicting damage");
                commands(mc,"gamerule minecraft:natural_health_regeneration true","clear @a","effect clear @a","effect give @a instant_health 1 3 true",
                        give("weapon.mainhand","ic2:containment_box[container=[{slot:0,item:{id:\"ic2:plutonium\",count:23}}]]"));
                pause=12;
            }
            case 48 -> {
                if (!id(hand).equals("ic2:containment_box")) return false;
                var items=hand.get(DataComponents.CONTAINER);
                check(items!=null && items.nonEmptyItemCopyStream().anyMatch(s->id(s).equals("ic2:plutonium") && s.getCount()==23),
                        "missing nested fuel");
                check(!player.hasEffect(Radiation.effect()),"contained fuel still irradiating");
                commands(mc,"gamemode creative @a",give("weapon.mainhand","ic2:uranium_fuel_rod"));
                pause=20;
            }
            case 49 -> {
                var exposure=player.getEffect(Radiation.effect());
                if (exposure==null || !player.isCreative()) return false;
                check(exposure.getDuration()>175 && exposure.getAmplifier()==100 &&
                        player.getHealth()==player.getMaxHealth(),"creative radiation immunity");
                commands(mc,"clear @a","gamemode survival @a",give("weapon.mainhand","ic2:iodine_tablet 2"));
                pause=4;
            }
            case 50 -> {
                if (player.isCreative() || !id(hand).equals("ic2:iodine_tablet")) return false;
                mc.gameMode.useItem(player,InteractionHand.MAIN_HAND);
            }
            case 51 -> {
                var exposure=player.getEffect(Radiation.effect());
                if (exposure==null || !hand.isEmpty()) return false;
                check(exposure.getAmplifier()==0 && exposure.getDuration()<160,"iodine response "+exposure);
                commands(mc,give("armor.head","ic2:quantum_helmet[custom_data={ic2Charge:10000}]"));
            }
            case 52 -> {
                if (!id(head).equals("ic2:quantum_helmet") || player.hasEffect(Radiation.effect())) return false;
                check(EnergizedItem.charge(head)==0,"missing cleanse charge");
                commands(mc,"clear @a","effect clear @a","time set day","tp @a 8.5 78 8.5 0 0",
                        give("armor.head","ic2:nightvision_goggles[custom_data={ic2Charge:10000}]"));
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                pause=15;
            }
            case 53 -> {
                if (!id(head).equals("ic2:nightvision_goggles") || !chest.isEmpty()) return false;
                capture(mc,"goggles",0);
                press(mc,2,"alt","hud");
                pause=12;
            }
            case 54 -> {
                check(hud==0 && tag(head).getIntOr("toggleTimer",0)==0,"goggles accepted an armour HUD command");
                press(mc,2,"alt","hud","mode");
                pause=14;
            }
            case 55 -> {
                if (!tag(head).getBooleanOr("active",false) || !player.hasEffect(MobEffects.BLINDNESS)) return false;
                check(hud==0 && EnergizedItem.charge(head)<10000,"goggles toggle priority / charge");
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                commands(mc,"fill 2 77 2 14 84 14 black_concrete hollow");
                pause=18;
            }
            case 56 -> {
                if (!player.hasEffect(MobEffects.NIGHT_VISION) || player.hasEffect(MobEffects.BLINDNESS)) return false;
                press(mc,2,"alt","mode");
                pause=14;
            }
            case 57 -> {
                if (tag(head).getBooleanOr("active",true)) return false;
                commands(mc,"fill 2 78 2 14 95 14 air","fill 3 78 3 13 83 3 white_concrete",
                        "clear @a","effect clear @a","tp @a 8.5 78 8.5 180 0",
                        give("armor.head","ic2:nano_helmet[custom_data={ic2Charge:750000,HudMode:2s}]"),
                        give("armor.chest","ic2:batpack[custom_data={ic2Charge:42123}]"),
                        give("weapon.mainhand","ic2:drill"),
                        give("weapon.offhand","ic2:diamond_drill[custom_data={ic2Charge:530}]"));
                pause=20;
            }
            case 58 -> {
                if (!id(hand).equals("ic2:drill") || !id(chest).equals("ic2:batpack") || hud!=2) return false;
                check(EnergizedItem.charge(hand)==0 && EnergizedItem.charge(chest)==42123
                        && EnergizedItem.charge(player.getOffhandItem())==530,"idle transfer");
                capture(mc,"pack-idle",3);
                mc.gameMode.useItem(player,InteractionHand.MAIN_HAND);
            }
            case 59 -> {
                if (EnergizedItem.charge(hand)!=30000 || EnergizedItem.charge(chest)!=12123) return false;
                check(EnergizedItem.charge(player.getOffhandItem())==530,"other hand received energy");
                capture(mc,"pack-ready",3);
                commands(mc,"gamemode creative @a",give("weapon.mainhand","ic2:drill"));
            }
            case 60 -> {
                if (!player.isCreative() || EnergizedItem.charge(hand)!=0) return false;
                mc.gameMode.useItem(player,InteractionHand.MAIN_HAND);
            }
            case 61 -> {
                check(EnergizedItem.charge(hand)==0 && EnergizedItem.charge(chest)==12123,"creative transferred EU");
                commands(mc,"gamemode survival @a",give("weapon.mainhand","air"),give("weapon.offhand","air"),
                        give("armor.chest","minecraft:diamond_chestplate[damage=12,custom_data={hasIC2Jetpack:1b,ic2Charge:14237}]"));
                pause=14;
            }
            case 62 -> {
                if (player.isCreative() || JetpackAttachment.cell(chest)==null || chest.getDamageValue()!=12) return false;
                capture(mc,"mounted",11);
                commands(mc,give("armor.chest","minecraft:diamond_chestplate[damage=12,custom_data={hasIC2Jetpack:1b,ic2Charge:14237,jetpack:1b}]"));
            }
            case 63 -> {
                if (!tag(chest).getBooleanOr("jetpack",false)) return false;
                capture(mc,"marked",11);
                commands(mc,give("armor.head","air"),
                        give("armor.chest","minecraft:diamond_chestplate[damage=527,custom_data={hasIC2Jetpack:1b,ic2Charge:14237}]"));
            }
            case 64 -> {
                if (!head.isEmpty() || chest.getDamageValue()!=527) return false;
                check(chest.getMaxDamage()==528,"unexpected diamond chestplate durability");
                commands(mc,"damage @p 4 minecraft:cactus");
                pause=14;
            }
            case 65 -> {
                if (!id(chest).equals("ic2:jetpack_electric")) return false;
                check(EnergizedItem.charge(chest)==14237 && JetpackAttachment.cell(chest)==null
                        && player.getInventory().getNonEquipmentItems().stream().allMatch(ItemStack::isEmpty),
                        "jetpack recovery after chestplate broke");
                commands(mc,"clear @a",give("weapon.mainhand","ic2:iridium_drill[custom_data={ic2Charge:1300}]"));
            }
            case 66,69 -> {
                if (!id(hand).equals("ic2:iridium_drill") || !chest.isEmpty()) return false;
                enchantments(mc,hand,step==69);
                press(mc,4,"mode");
                pause=1;
            }
            case 67,70 -> {
                check(Controls.mode(player),"mode key lost");
                mc.gameMode.useItem(player,InteractionHand.MAIN_HAND);
            }
            case 68,71 -> {
                if (tag(hand).getIntOr("ic2Mode",0)!=(step==68?1:0)) return false;
                enchantments(mc,hand,step==68);
                if (step==71) {
                    commands(mc,"clear @a",give("weapon.mainhand",
                            "ic2:nano_chestplate[custom_data={hasIC2Jetpack:1b,ic2Charge:275000}]"));
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                }
            }
            case 72 -> {
                if (!id(hand).equals("ic2:nano_chestplate") || JetpackAttachment.cell(hand)==null) return false;
                mc.gameMode.useItem(player,InteractionHand.MAIN_HAND);
                pause=15;
            }
            case 73 -> {
                if (!hand.isEmpty() || !id(chest).equals("ic2:nano_chestplate")) return false;
                check(EnergizedItem.charge(chest)==275000 && JetpackAttachment.cell(chest)!=null,
                        "attachment metadata after right-click equip");
                capture(mc,"attached-nano",7);
                commands(mc,give("armor.chest","minecraft:elytra[damage=40,custom_data={hasIC2Jetpack:1b,ic2Charge:9500}]"));
                pause=15;
            }
            case 74 -> {
                if (!id(chest).equals("minecraft:elytra") || chest.getDamageValue()!=40) return false;
                check(JetpackAttachment.cell(chest)!=null && EnergizedItem.charge(chest)==9500,"elytra attachment lost");
                capture(mc,"attached-elytra",0);
                System.out.println("IC2_WEARABLES_PASS goggles, idle pack, right-click, alternate hand, creative, chest break, iridium, nano and elytra");
                commands(mc,"clear @a","effect clear @a");
            }
            default -> throw new IllegalStateException("Invalid equipment phase");
        }
        delay=pause;
        return true;
    }
}
