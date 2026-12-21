package ic2probe;

import com.mojang.blaze3d.platform.Window;
import ic2.port.generation.GeneratorEntity;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.DustParticle;
import net.minecraft.client.particle.FlameParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SmokeParticle;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.registries.BuiltInRegistries;

import static ic2probe.UXProbe.commands;
import static ic2probe.UXProbe.screenshot;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/** A real client in the marked, disposable IC2Review world. No audio or particle options are changed. */
final class EffectsSurvey {
    private static final String INDUCTION = "machines/induction_furnace/induction_";
    private static final String ELECTRIC = "machines/electro_furnace/electro_furnace_";
    private static final BlockPos LAMP = new BlockPos(8,79,8), MILL = new BlockPos(14,79,8);
    private static final String REACTOR = "generators/nuclear_reactor/nuclear_reactor_loop";
    private static final String GEIGER = "generators/nuclear_reactor/geiger_";
    private static final String MATTER = "generators/mass_fabricator/mass_fab_loop";
    private static final String SCRAP = "generators/mass_fabricator/mass_fab_scrap_solo";
    private static final String CHARGED = "machines/teleporter/tele_charged_loop";
    private static final String USE = "machines/teleporter/tele_use";
    private static final BlockPos SEND = new BlockPos(5,79,8), RECEIVE = new BlockPos(11,79,8);
    private static final String ROD = "item replace block 11 79 8 container.";
    private static final String QUAD = " with ic2:quad_uranium_fuel_rod";

    private int ticks;
    private boolean muted;
    private final Map<String,Integer> lastLoop = new HashMap<>();
    private final List<SoundInstance> sounds = new ArrayList<>();
    private final Set<Particle> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    private final SoundEventListener listener = (instance,event,range,loaded) -> {
        // The review world contains a separate running production line within earshot.
        // Count only the machines on our test row, even for one-shots and muted retries.
        if (!instance.getIdentifier().getNamespace().equals("ic2")
                || instance.getY() != 79.5 || instance.getZ() != 8.5
                || instance.getX() < 3.5 || instance.getX() > 14.5) return;
        sounds.add(instance);
        if (instance.isLooping()) lastLoop.put(instance.getIdentifier().getPath(),ticks);
        System.out.println("IC2_EFFECTS_SOUND "+instance.getIdentifier()+" loop="+instance.isLooping()+
                " x="+instance.getX()+" loaded="+loaded);
    };
    private Method focus;
    private boolean focused;
    private int step, delay, retries;
    private int core, chamber, macerator, flame, sendBurst, receiveBurst, green, blueAfter;
    private int blueLeft, blueRight, ironFlame, kilnFlame;
    private Field groups, particles, unbatched, red, greenChannel, blue;

    private static Field field(Class<?> owner,String name) throws Exception {
        Field f = owner.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private void attach(Minecraft mc) throws Exception {
        groups = field(ParticleEngine.class,"particles");
        particles = field(ParticleGroup.class,"particles");
        unbatched = field(ParticleEngine.class,"particlesToAdd");
        red = field(SingleQuadParticle.class,"rCol");
        greenChannel = field(SingleQuadParticle.class,"gCol");
        blue = field(SingleQuadParticle.class,"bCol");
        focused = mc.isWindowActive();
        focus = Window.class.getDeclaredMethod("onFocus",boolean.class);
        focus.setAccessible(true);
        muted = mc.options.getFinalSoundSourceVolume(SoundSource.BLOCKS)==0;
        System.out.println("IC2_EFFECTS_AUDIO "+(muted ? "muted, observing requests" : "live channels"));
        mc.getSoundManager().addListener(listener);
    }

    private void finish(Minecraft mc) throws Exception {
        mc.getSoundManager().removeListener(listener);
        if (!focused && focus != null) focus.invoke(mc.getWindow(),false);
    }

    private long heard(String path,boolean loop) {
        return sounds.stream().filter(s -> s.getIdentifier().getPath().equals(path) && s.isLooping()==loop).count();
    }

    private boolean playing(Minecraft mc,String path) {
        // SoundEngine notifies listeners before rejecting a muted channel. A looping IC2
        // channel retries after 20 client ticks. Allow four ticks for event ordering, then
        // require its requests to cease. Never turn up the tester's volume.
        if (muted) return ticks-lastLoop.getOrDefault(path,-1000)<=24;
        for (var sound:sounds) {
            if (!sound.getIdentifier().getPath().equals(path) || !sound.isLooping()) continue;
            if (sound instanceof TickableSoundInstance voice && voice.isStopped()) continue;
            if (mc.getSoundManager().isActive(sound)) return true;
        }
        return false;
    }

    private static boolean lit(Minecraft mc, int x, String block) {
        var state = mc.level.getBlockState(new BlockPos(x,79,8));
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals("ic2:" + block)
                && state.getValue(LIT) && state.getLightEmission()==0;
    }

    /** Both the render groups and the pending queue are observed, because spawn order within
     * a client tick depends on loader order. Identity de-duplication counts each particle once. */
    private void observe(Minecraft mc) throws Exception {
        blueLeft = blueRight = 0;
        observe((Iterable<?>)unbatched.get(mc.particleEngine));
        for (var group:((Map<?,?>)groups.get(mc.particleEngine)).values()) observe((Iterable<?>)particles.get(group));
        sendBurst = Math.max(sendBurst,blueLeft);
        receiveBurst = Math.max(receiveBurst,blueRight);
    }

    private void observe(Iterable<?> batch) throws Exception {
        for (var object:batch) {
            var particle = (Particle)object;
            if (!(particle instanceof SmokeParticle || particle instanceof FlameParticle
                    || particle instanceof DustParticle) || !seen.add(particle)) continue;
            var at = particle.getBoundingBox().getCenter();
            if (at.y < 78.8 || at.y > 82.5 || at.z < 7.8 || at.z > 9.3) continue;
            if (particle instanceof SmokeParticle) {
                if (Math.abs(at.x-5.5)<.5 && at.y >= 79.8) macerator++;
                if (Math.abs(at.x-10.5)<.5 && at.y >= 79.8) chamber++;
                if (Math.abs(at.x-11.5)<.5 && at.y >= 79.8) core++;
            } else if (particle instanceof FlameParticle) {
                if (Math.abs(at.x-7.5)<.5) flame++;
                if (step>=10 && Math.abs(at.x-6.02)<.15 && Math.abs(at.z-8.5)<.48) ironFlame++;
                if (step>=10 && Math.abs(at.x-11.5)<.48 && Math.abs(at.z-9.02)<.15) kilnFlame++;
            }
            else if (particle instanceof DustParticle && at.y >= 79.9 && red.getFloat(particle)==0) {
                if (greenChannel.getFloat(particle)>0 && blue.getFloat(particle)==0 && Math.abs(at.x-11.5)<.6)
                    green++;
                if (blue.getFloat(particle)>0 && greenChannel.getFloat(particle)==0) {
                    if (Math.abs(at.x-5.5)<.6) blueLeft++;
                    if (Math.abs(at.x-11.5)<.6) { blueRight++; if (step==8) blueAfter++; }
                }
            }
        }
    }

    private String counts() {
        return "particles core="+core+" chamber="+chamber+" macerator="+macerator+" generator="+flame
                +" iron="+ironFlame+" kiln="+kilnFlame
                +" flash="+sendBurst+"/"+receiveBurst+" green="+green+" restored="+blueAfter;
    }

    private boolean light(Minecraft mc,int expected,boolean attached) {
        var state = mc.level.getBlockState(LAMP);
        int source = mc.level.getBrightness(LightLayer.BLOCK,LAMP);
        int front = mc.level.getBrightness(LightLayer.BLOCK,LAMP.south());
        if (attached && (!BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals("ic2:luminator_flat")
                || state.getValue(LIT)!=(expected>0)) || !attached && !state.isAir()
                || state.getLightEmission()!=expected || source!=expected || front!=Math.max(0,expected-1)) {
            if (retries%40==0)
                System.out.println("IC2_EFFECTS_WAIT_LIGHT "+step+" "+state+" "+source+"/"+front);
            return false;
        }
        System.out.println("IC2_EFFECTS_LIGHT "+step+" "+source+"/"+front+" attached="+attached);
        return true;
    }

    private boolean mill(Minecraft mc) throws Exception {
        if (!(mc.level.getBlockEntity(MILL) instanceof GeneratorEntity tile) || tile.rotorMotion().speed()!=20)
            return false;
        var renderer = mc.getBlockEntityRenderDispatcher().getRenderer(tile);
        if (renderer==null) throw new IllegalStateException("Missing watermill renderer");
        var frame = renderer.createRenderState();
        renderer.extractRenderState(tile,frame,0,mc.player.position(),null);
        Field angle = field(frame.getClass(),"angle");
        float start = angle.getFloat(frame);
        renderer.extractRenderState(tile,frame,.5f,mc.player.position(),null);
        float advance = (360 + angle.getFloat(frame) - start) % 360;
        if (Math.abs(advance-10)>.01 || field(frame.getClass(),"diameter").getInt(frame)!=2
                || field(frame.getClass(),"facing").get(frame)!=Direction.SOUTH)
            throw new IllegalStateException("Unexpected watermill blade angle "+advance);
        System.out.println("IC2_EFFECTS_ROTOR south diameter=2 halfTick="+advance);
        return true;
    }

    private boolean advance(Minecraft mc) throws Exception {
        switch (step) {
            case 0 -> commands(mc,"time set noon","weather clear","gamemode creative @a","clear @a",
                    "fill 1 78 1 15 86 15 air","fill 1 77 1 15 77 15 smooth_stone",
                    "fill 4 78 7 12 82 7 stone_bricks","fill 4 78 8 12 78 8 smooth_stone",
                    "tp @a 8.5 78 14.5 180 0",
                    "setblock 4 79 8 ic2:induction_furnace[facing=south]{eu:5000,heat:300}",
                    "setblock 4 78 8 redstone_block","setblock 5 79 8 ic2:macerator[facing=south]{ic2Energy:1200}",
                    "item replace block 5 79 8 container.0 with minecraft:raw_copper",
                    "setblock 7 79 8 ic2:generator[facing=south]",
                    "item replace block 7 79 8 container.0 with minecraft:coal",
                    "setblock 8 79 8 ic2:matter_generator[facing=south]{eu:100,previous:100,scrap:5000}",
                    "setblock 11 79 8 ic2:nuclear_reactor[facing=south]{ic2Heat:3500}",
                    "setblock 10 79 8 ic2:reactor_chamber",
                    ROD+"0 with ic2:uranium_fuel_rod","setblock 11 78 8 redstone_block");
            case 1 -> {
                if (!lit(mc,5,"macerator") || !lit(mc,7,"generator") || !lit(mc,8,"matter_generator")
                        || !lit(mc,11,"nuclear_reactor") || !playing(mc,REACTOR) || !playing(mc,GEIGER+"low_eu")
                        || !playing(mc,MATTER) || !playing(mc,SCRAP) || !playing(mc,"generators/generator_loop")
                        || heard("machines/macerator_op",false)==0 || core==0 || chamber==0 || flame==0 || macerator==0)
                    return false;
                if (!lit(mc,4,"induction_furnace") || heard(INDUCTION+"start",false)!=0)
                    throw new IllegalStateException("Induction standby");
                screenshot(mc,"effects-active");
                commands(mc,"item replace block 4 79 8 container.0 with minecraft:raw_gold",
                        "item replace block 5 79 8 container.0 with minecraft:air",
                        "data merge block 8 79 8 {scrap:0}","data merge block 11 79 8 {ic2Heat:0,ic2Phase:0}",
                        ROD+"0"+QUAD,ROD+"1"+QUAD,ROD+"2"+QUAD);
            }
            case 2 -> {
                if (heard(INDUCTION+"start",false)==0 || playing(mc,SCRAP) || !playing(mc,MATTER) || !playing(mc,GEIGER+"med_eu")
                        || playing(mc,GEIGER+"low_eu") || heard("machines/interrupt_one",false)==0) return false;
                commands(mc,ROD+"2 with minecraft:air",ROD+"9"+QUAD,ROD+"10"+QUAD,
                        "data merge block 11 79 8 {ic2Heat:0,ic2Phase:0}");
            }
            case 3 -> {
                if (!playing(mc,GEIGER+"high_eu") || playing(mc,GEIGER+"med_eu")) return false;
                commands(mc,"item replace block 4 79 8 container.0 with minecraft:air",
                        "setblock 11 78 8 smooth_stone","setblock 8 78 8 redstone_block",
                        "data merge block 11 79 8 {ic2Heat:3500,ic2Phase:0}");
            }
            case 4 -> {
                if (heard(INDUCTION+"stop",false)==0 || playing(mc,REACTOR) || playing(mc,GEIGER+"high_eu") || playing(mc,MATTER)
                        || !lit(mc,11,"nuclear_reactor")) return false;
                commands(mc,"fill 4 78 8 12 80 8 air","kill @e[type=item,x=4,y=78,z=7,dx=8,dy=3,dz=2]",
                        "setblock 5 78 8 redstone_block","setblock 11 78 8 redstone_block",
                        "setblock 5 79 8 ic2:teleporter{ic2Target:"+RECEIVE.asLong()+"L}",
                        "setblock 11 79 8 ic2:teleporter{ic2Target:"+SEND.asLong()+"L}",
                        "setblock 4 79 8 ic2:batbox[facing=west]",
                        "summon pig 5.5 80 8.5 {NoAI:1b,NoGravity:1b,Tags:[ic2_effects]}");
            }
            case 5 -> {
                if (!lit(mc,5,"teleporter") || !lit(mc,11,"teleporter") || !playing(mc,CHARGED)) return false;
                if (heard(USE,false)>0 || green>0) throw new IllegalStateException("Unpaid teleport");
                commands(mc,"data merge block 4 79 8 {ic2Energy:40000}");
            }
            case 6 -> {
                if (heard(USE,false)<2 || sendBurst<20 || receiveBurst<20 || green==0) return false;
                if (heard(USE,false)!=2 || sounds.stream().filter(s->s.getIdentifier().getPath().equals(USE))
                        .anyMatch(s->s.getX()!=5.5)) throw new IllegalStateException("Duplicate or misplaced TeleUse");
                screenshot(mc,"effects-arrival");
            }
            case 7 -> {
                // Give the receiving pad the full 20-tick cooldown.
            }
            case 8 -> {
                if (blueAfter==0) return false;
                screenshot(mc,"effects-ready");
                // Clear the tagged passenger and its drop behind the backdrop so neither
                // can appear on top of the coke kiln in the next scene.
                commands(mc,"tp @e[tag=ic2_effects] 1.5 78 1.5","kill @e[tag=ic2_effects]",
                        "kill @e[type=item,x=1,y=77,z=1,dx=1,dy=3,dz=1,nbt={Item:{id:\"minecraft:porkchop\"}}]",
                        "fill 4 78 8 12 81 8 air");
            }
            case 9 -> {
                if (playing(mc,CHARGED) || playing(mc,"generators/generator_loop")) return false;
                commands(mc,"time set midnight","fill 1 78 1 15 86 15 air",
                        "fill 1 77 1 15 77 15 smooth_stone","fill 2 78 7 15 80 7 stone_bricks",
                        "fill 2 78 8 15 78 8 smooth_stone","tp @a 8.5 78 15.5 180 1",
                        "setblock 3 79 8 ic2:electric_furnace[facing=south]{ic2Energy:600}",
                        "item replace block 3 79 8 container.0 with minecraft:raw_gold",
                        "setblock 5 79 8 ic2:iron_furnace[facing=east]",
                        "item replace block 5 79 8 container.0 with ic2:tin_dust 3",
                        "item replace block 5 79 8 container.2 with minecraft:coal",
                        "setblock 8 79 6 ic2:batbox[facing=south]{ic2Energy:500}",
                        "setblock 8 79 7 ic2:insulated_tin_cable",
                        "setblock 8 79 8 ic2:luminator_flat[facing=south]",
                        "setblock 8 78 8 redstone_block",
                        "fill 10 78 6 12 80 8 ic2:refractory_bricks","setblock 11 79 7 air",
                        "setblock 11 80 7 ic2:coke_kiln_hatch","setblock 11 78 7 ic2:coke_kiln_grate",
                        "setblock 11 79 8 ic2:coke_kiln[facing=south]",
                        "item replace block 11 80 7 container.0 with minecraft:coal",
                        "setblock 14 79 8 ic2:water_generator[facing=south]",
                        "item replace block 14 79 8 container.0 with minecraft:water_bucket");
            }
            case 10 -> {
                if (!lit(mc,3,"electric_furnace") || !lit(mc,5,"iron_furnace") || !lit(mc,11,"coke_kiln")
                        || heard(ELECTRIC+"start",false)==0 || !playing(mc,"machines/iron_furnace_op")
                        || !light(mc,15,true) || !mill(mc)) return false;
                screenshot(mc,"effects-machines");
                commands(mc,"item replace block 3 79 8 container.0 with minecraft:air","tp @a 8.5 78 12.5 180 1");
            }
            case 11 -> {
                if (heard(ELECTRIC+"stop",false)==0 || playing(mc,ELECTRIC+"loop") ||
                        mc.player.position().distanceTo(Vec3.atCenterOf(LAMP))>4.5) return false;
                mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(LAMP).add(0,0,-.4),Direction.SOUTH,LAMP,false));
                commands(mc,"item replace block 3 79 8 container.0 with minecraft:raw_gold 3");
            }
            case 12 -> {
                if (heard(ELECTRIC+"start",false)<2 || !light(mc,0,true)) return false;
                commands(mc,"setblock 8 78 8 smooth_stone");
            }
            case 13 -> {
                if (!light(mc,15,true)) return false;
                // Removing the battery leaves a valid support and at most 5 EU in the lamp.
                commands(mc,"setblock 8 79 6 air");
            }
            case 14 -> {
                if (!playing(mc,ELECTRIC+"loop") || ironFlame==0 || kilnFlame==0 || !light(mc,0,true)) return false;
                screenshot(mc,"effects-dark");
                commands(mc,"setblock 8 79 6 ic2:batbox[facing=south]{ic2Energy:100}");
            }
            case 15 -> {
                if (!light(mc,15,true)) return false;
                commands(mc,"setblock 8 79 7 air","setblock 14 79 8 air",
                        "item replace block 3 79 8 container.0 with minecraft:air","setblock 5 79 8 air");
            }
            case 16 -> {
                if (heard(ELECTRIC+"stop",false)<2 || playing(mc,ELECTRIC+"loop")
                        || playing(mc,"machines/iron_furnace_op") || !mc.level.getBlockState(MILL).isAir()
                        || !light(mc,0,false)) return false;
                System.out.println("IC2_EFFECTS_PASS "+counts()+" geiger low/medium/high, scrap, cooldown, "
                        +"furnace, rotor, lamp 15/14 and 0/0");
            }
            default -> throw new IllegalStateException("Unexpected effects step "+step);
        }
        return true;
    }

    boolean tick(Minecraft mc) throws Exception {
        try {
            ++ticks;
            if (focus==null) attach(mc);
            if (!mc.isWindowActive()) focus.invoke(mc.getWindow(),true);
            observe(mc);
            if (delay>0) { delay--; return false; }
            if (++retries>150) throw new IllegalStateException("Effects timeout at "+step+" "+counts()+" sounds="+sounds.size());
            if (!advance(mc)) return false;
            System.out.println("IC2_EFFECTS_STEP "+step+" "+counts());
            retries=0;
            delay=switch(step) {case 0 -> 35; case 5,6 -> 0; case 7,13 -> 24; case 9 -> 12; default -> 8;};
            if (step++==16) {
                finish(mc);
                return true;
            }
            return false;
        } catch (Throwable failure) {
            commands(mc,"setblock 11 78 8 smooth_stone");
            finish(mc);
            throw failure;
        }
    }
}
