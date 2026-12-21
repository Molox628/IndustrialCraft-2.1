package ic2probe;

import com.mojang.blaze3d.platform.Window;
import ic2.port.energy.EnergizedItem;
import ic2.port.energy.WireEntity;
import ic2.port.materials.Obscuration.Sample;
import ic2.port.materials.WallEntity;
import ic2.port.equipment.Controls;
import ic2.port.transport.TransportContent;
import java.lang.reflect.Method;
import java.util.Arrays;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static ic2probe.UXProbe.commands;
import static ic2probe.UXProbe.screenshot;
import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/** In-game key bindings and real interactions across the integrated client/server connection. */
final class ConstructionSurvey {
    private static final BlockPos LAMP = new BlockPos(8,79,8);
    private static final BlockPos ANCHOR = new BlockPos(8,79,7);
    private int step, delay, retry;
    private KeyMapping mode;
    private Sample leaves, grass, tin;
    private Method focus;
    private boolean focused;

    private static String give(String id) {
        return "item replace entity @a weapon.mainhand with ic2:"+id;
    }
    private static void click(Minecraft mc,BlockPos pos) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0,0,.5),Direction.SOUTH,pos,false);
        mc.gameMode.useItemOn(mc.player,MAIN_HAND,hit);
    }
    private static String key(Minecraft mc,BlockPos pos) {
        return BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(pos).getBlock()).toString();
    }
    private static CompoundTag tag(Minecraft mc) {
        return mc.player.getMainHandItem().getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
    }
    private static void tooltip(Minecraft mc, String expected) {
        var lines = Screen.getTooltipFromItem(mc, mc.player.getMainHandItem()).stream().map(Component::getString).toList();
        if (!lines.contains(expected) || expected.startsWith("ic2."))
            throw new IllegalStateException("Missing tooltip " + expected + " in " + lines);
    }
    private boolean advance(Minecraft mc) {
        var player = mc.player;
        var hand = BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()).toString();
        var data = tag(mc);
        switch (step) {
            case 0 -> {
                commands(mc,"time set midnight","weather clear","gamemode survival @a","clear @a",
                        "fill 1 78 1 15 87 15 air","fill 1 77 1 15 77 15 smooth_stone",
                        "fill 4 78 7 12 82 7 stone_bricks","tp @a 8.5 78 11.5 180 3",
                        "setblock 6 79 8 ic2:insulated_copper_cable","setblock 10 79 8 ic2:insulated_copper_cable",
                        give("luminator_flat"));
            }
            case 1 -> {
                if (!hand.equals("ic2:luminator_flat") || !key(mc,ANCHOR).equals("minecraft:stone_bricks")) return false;
                click(mc,ANCHOR);
            }
            case 2 -> {
                if (!key(mc,LAMP).equals("ic2:luminator_flat") || !player.getMainHandItem().isEmpty()) return false;
                screenshot(mc,"construction-lamp-off");
                commands(mc,give("re_battery[custom_data={ic2Charge:555}]"));
            }
            case 3 -> {
                if (data.getIntOr("ic2Charge",0)!=555) return false;
                click(mc,LAMP);
            }
            case 4 -> {
                if (data.getIntOr("ic2Charge",0)!=0 || mc.level.getBlockState(LAMP).getValue(LIT)) return false;
                commands(mc,"clear @a");
            }
            case 5 -> {
                if (!player.getMainHandItem().isEmpty()) return false;
                click(mc,LAMP);
            }
            case 6 -> {
                if (!mc.level.getBlockState(LAMP).getValue(LIT)) return false;
                screenshot(mc,"construction-lamp-on");
                commands(mc,"time set day", "setblock 8 79 8 air",
                        give("foam_sprayer[custom_data={ic2Foam:12,ic2FoamRemainder:37}]"));
            }
            case 7,11 -> {
                if (!hand.equals("ic2:foam_sprayer")) return false;
                mode.setDown(true);
            }
            case 8,12 -> {
                if (!Controls.mode(player)) return false;
                mc.gameMode.useItem(player,MAIN_HAND);
            }
            case 9,13 -> {
                if (data.getBooleanOr("ic2Single",false)!=(step==9)) return false;
                mode.setDown(false);
                screenshot(mc,step==9?"construction-single":"construction-normal");
            }
            case 10,14 -> {
                if (Controls.mode(player)) return false;
                if (step==14) {
                    if (!key(mc,LAMP).equals("ic2:foam") || data.getIntOr("ic2Foam",-1)!=11)
                        throw new IllegalStateException("Single mode should spend 100 mB");
                    commands(mc,"setblock 8 79 8 air");
                } else click(mc,ANCHOR);
            }
            case 15 -> {
                if (!mc.level.isEmptyBlock(LAMP)) return false;
                click(mc,ANCHOR);
            }
            case 16 -> {
                if (data.getIntOr("ic2Foam",-1)!=1 || data.getIntOr("ic2FoamRemainder",-1)!=37) return false;
                int blocks=0;
                for (var pos:BlockPos.betweenClosed(LAMP.offset(-3,-3,-3),LAMP.offset(3,3,3)))
                    if (key(mc,pos).equals("ic2:foam") || key(mc,pos).equals("ic2:wall")) blocks++;
                if (blocks!=10) return false;
                screenshot(mc,"construction-spray");
            }
            case 17 -> {
                commands(mc,"time set noon","clear @a","fill 2 78 3 14 86 13 air",
                        "fill 3 78 6 13 83 6 smooth_stone","tp @a 8.5 78 12.5 180 1",
                        "setblock 5 81 8 ic2:double_insulated_gold_cable[color=red]",
                        "setblock 6 81 8 ic2:insulated_copper_cable[color=red]",
                        "setblock 7 81 8 ic2:insulated_copper_cable[color=red]{ic2Foam:1}",
                        "setblock 8 81 8 ic2:insulated_copper_cable[color=red]{ic2Foam:2,ic2FoamColor:11}",
                        "setblock 9 81 8 ic2:insulated_copper_cable[color=red]{ic2Foam:2,ic2Surface:4}",
                        "setblock 10 81 8 ic2:splitter_cable","setblock 11 81 8 ic2:glass_cable",
                        "setblock 5 79 8 ic2:bronze_pipe_tiny","setblock 6 79 8 ic2:bronze_pipe_small",
                        "setblock 7 79 8 ic2:bronze_pipe_large","setblock 8 79 8 ic2:bronze_pipe_medium",
                        "setblock 9 79 8 ic2:steel_pipe_large","setblock 10 79 8 ic2:steel_pipe_medium",
                        "setblock 11 79 8 ic2:steel_pipe_small","setblock 11 78 8 ic2:steel_pipe_tiny",
                        give("pump_lv_cover"));
            }
            case 18 -> {
                if (!hand.equals("ic2:pump_lv_cover") || !TransportContent.canTargetPipe(mc.level,LAMP,
                        Direction.SOUTH,player.getMainHandItem())) return false;
                if (!(mc.level.getBlockEntity(LAMP.above(2)) instanceof WireEntity painted) || !painted.hardened()
                        || !(mc.level.getBlockEntity(LAMP.above(2).west()) instanceof WireEntity wet) || !wet.isFoamed()
                        || !(mc.level.getBlockEntity(LAMP.above(2).east()) instanceof WireEntity brick)
                        || brick.getUpdateTag(mc.level.registryAccess()).getIntOr("ic2Surface",0)!=4) return false;
                click(mc,LAMP);
            }
            case 19 -> {
                if (!player.getMainHandItem().isEmpty()) return false;
                screenshot(mc,"construction-wiring");
                commands(mc,give("crowbar"));
            }
            case 20 -> {
                if (!hand.equals("ic2:crowbar") || !TransportContent.canTargetPipe(mc.level,LAMP,
                        Direction.SOUTH,player.getMainHandItem())) return false;
                screenshot(mc,"construction-cover");
                click(mc,LAMP);
            }
            case 21 -> {
                if (player.getMainHandItem().getDamageValue()!=1 || TransportContent.canTargetPipe(mc.level,LAMP,
                        Direction.SOUTH,player.getMainHandItem())) return false;
                screenshot(mc,"construction-uncovered");
            }
            case 22 -> commands(mc,"clear @a","gamemode creative @a","tp @a 8.5 78 12.5 180 -28");
            case 23 -> {
                var pos = LAMP.above(2);
                if (!player.isCreative() || !player.getMainHandItem().isEmpty()
                        || !(mc.level.getBlockEntity(pos) instanceof WireEntity wire) || !wire.hardened()) return false;
                // The client predicts a complete removal. The server cancels that removal and sends the bare cable back.
                System.out.println("IC2_SHELL_BREAK " + mc.gameMode.startDestroyBlock(pos,Direction.SOUTH)
                        + " player=" + player.position() + " ray=" + mc.hitResult);
            }
            case 24 -> {
                var pos = LAMP.above(2);
                if (!(mc.level.getBlockEntity(pos) instanceof WireEntity wire) || wire.isFoamed()) {
                    if (retry == 10) {
                        screenshot(mc,"construction-check");
                        System.out.println("IC2_SHELL_CLIENT " + mc.level.getBlockState(pos) + " "
                                + (mc.level.getBlockEntity(pos) instanceof WireEntity current
                                ? current.getUpdateTag(mc.level.registryAccess()) : "missing"));
                        var server = mc.getSingleplayerServer();
                        server.execute(() -> {
                            var world = server.overworld();
                            System.out.println("IC2_SHELL_SERVER " + world.getBlockState(pos) + " "
                                    + (world.getBlockEntity(pos) instanceof WireEntity current
                                    ? current.getUpdateTag(world.registryAccess()) : "missing"));
                        });
                    }
                    return false;
                }
                if (!wire.cable().color().id().equals("red") || wire.cable().insulation()!=1)
                    throw new IllegalStateException("Coating removal altered the conductor");
                screenshot(mc,"construction-stripped");
            }
            case 25 -> commands(mc,"gamemode survival @a","clear @a","fill 2 78 3 14 86 13 air",
                    "fill 3 78 6 13 83 6 smooth_stone","tp @a 8.5 78 12.5 180 0",
                    "setblock 7 79 8 ic2:wall[color=red]","setblock 9 79 8 ic2:insulated_copper_cable{ic2Foam:2}",
                    "setblock 8 79 8 ic2:rubber_leaves[persistent=true]",
                    give("obscurator[custom_data={ic2Charge:100000}]"));
            case 26 -> {
                if (!hand.equals("ic2:obscurator") || !key(mc,LAMP).equals("ic2:rubber_leaves")
                        || !key(mc,LAMP.west()).equals("ic2:wall") || mc.level.getBlockEntity(LAMP.west())!=null) return false;
                mc.options.keyShift.setDown(true);
            }
            case 27,36,43,48,52,54,63 -> {
                if (!player.isShiftKeyDown() || !(mc.hitResult instanceof BlockHitResult hit)
                        || !hit.getBlockPos().equals(LAMP) || hit.getDirection()!=Direction.SOUTH) return false;
                if (step==54 && data.getIntOr("ic2Charge",-1)!=20000) return false;
                click(mc,LAMP);
            }
            case 28 -> {
                var sample=Sample.read(player.getMainHandItem());
                if (sample==null || data.getIntOr("ic2Charge",-1)!=80000) return false;
                if (sample.side()!=Direction.SOUTH || !sample.state().is(mc.level.getBlockState(LAMP).getBlock())
                        || !sample.colors().equals(java.util.List.of(0xff000000 | 6723908)))
                    throw new IllegalStateException("Incorrect rubber leaf sample "+sample);
                leaves=sample;
                click(mc,LAMP);
            }
            case 29 -> {
                if (data.getIntOr("ic2Charge",-1)!=80000) throw new IllegalStateException("Repeat scan consumed EU");
                screenshot(mc,"construction-obscurator-scan");
                mc.options.keyShift.setDown(false);
            }
            case 30 -> {
                if (player.isShiftKeyDown()) return false;
                click(mc,LAMP.west());
            }
            case 31 -> {
                if (!key(mc,LAMP.west()).equals("ic2:printed_wall")
                        || !(mc.level.getBlockEntity(LAMP.west()) instanceof WallEntity wall)
                        || !leaves.equals(wall.skins().sides().get(Direction.SOUTH))
                        || data.getIntOr("ic2Charge",-1)!=75000) return false;
                click(mc,LAMP.west());
            }
            case 32 -> {
                if (data.getIntOr("ic2Charge",-1)!=75000) throw new IllegalStateException("Repeat print consumed EU");
                click(mc,LAMP.east());
            }
            case 33 -> {
                if (!(mc.level.getBlockEntity(LAMP.east()) instanceof WireEntity wire)
                        || !leaves.equals(wire.skins().sides().get(Direction.SOUTH))
                        || data.getIntOr("ic2Charge",-1)!=70000) return false;
                screenshot(mc,"construction-obscurator-faces");
            }
            case 34 -> commands(mc,"setblock 8 79 8 minecraft:grass_block");
            case 35 -> {
                if (!key(mc,LAMP).equals("minecraft:grass_block")) return false;
                mc.options.keyShift.setDown(true);
            }
            case 37 -> {
                var sample=Sample.read(player.getMainHandItem());
                if (sample==null || data.getIntOr("ic2Charge",-1)!=50000) return false;
                var source=mc.level.getBlockState(LAMP);
                int tint=mc.getBlockColors().getTintSource(source,0).colorInWorld(source,mc.level,LAMP);
                if (!sample.state().equals(source) || sample.side()!=Direction.SOUTH || sample.colors().size()!=2
                        || sample.colors().get(0)!=-1 || sample.colors().get(1)!=(tint|0xff000000))
                    throw new IllegalStateException("Incorrect grass overlay "+sample);
                grass=sample;
                mc.options.keyShift.setDown(false);
                commands(mc,"setblock 8 79 8 air");
            }
            case 38 -> {
                if (player.isShiftKeyDown() || !mc.level.isEmptyBlock(LAMP)) return false;
                var hit = new BlockHitResult(Vec3.atCenterOf(LAMP.west()).add(.5,0,0),Direction.EAST,LAMP.west(),false);
                mc.gameMode.useItemOn(mc.player,MAIN_HAND,hit);
            }
            case 39 -> {
                if (!(mc.level.getBlockEntity(LAMP.west()) instanceof WallEntity wall)
                        || !leaves.equals(wall.skins().sides().get(Direction.SOUTH))
                        || !grass.equals(wall.skins().sides().get(Direction.EAST))
                        || data.getIntOr("ic2Charge",-1)!=45000) return false;
                commands(mc,"tp @a 8.9 78 10.5 145 4");
            }
            case 40 -> {
                screenshot(mc,"construction-obscurator-grass");
                System.out.println("IC2_OBSCURATOR_PASS two scans, three prints, wall and cable, duplicate costs, charge=45000");
            }
            case 41 -> commands(mc,"setblock 8 79 8 ic2probe:sample_panel","tp @a 8.5 78 12.5 180 0");
            case 42 -> {
                if (!key(mc,LAMP).equals("ic2probe:sample_panel")) return false;
                mc.options.keyShift.setDown(true);
            }
            case 44 -> {
                var sample=Sample.read(player.getMainHandItem());
                if (sample==null || data.getIntOr("ic2Charge",-1)!=25000) return false;
                if (!sample.state().is(SamplePanel.block) || !sample.colors().equals(java.util.List.of(SamplePanel.TINT)))
                    throw new IllegalStateException("Missing external colour "+sample);
                mc.options.keyShift.setDown(false);
            }
            case 45 -> {
                if (player.isShiftKeyDown()) return false;
                click(mc,LAMP.west());
            }
            case 46 -> {
                var sample=Sample.read(player.getMainHandItem());
                if (sample==null || !(mc.level.getBlockEntity(LAMP.west()) instanceof WallEntity wall)
                        || !sample.equals(wall.skins().sides().get(Direction.SOUTH))
                        || !grass.equals(wall.skins().sides().get(Direction.EAST))
                        || data.getIntOr("ic2Charge",-1)!=20000) return false;
                screenshot(mc,"construction-obscurator-external");
                commands(mc,"setblock 8 79 8 minecraft:tinted_glass");
            }
            case 47 -> {
                if (!key(mc,LAMP).equals("minecraft:tinted_glass")) return false;
                mc.options.keyShift.setDown(true);
            }
            case 49 -> {
                mc.options.keyShift.setDown(false);
                var sample=Sample.read(player.getMainHandItem());
                if (sample==null || !sample.state().is(SamplePanel.block) || data.getIntOr("ic2Charge",-1)!=20000)
                    throw new IllegalStateException("Translucent source replaced sample "+sample);
                System.out.println("IC2_OBSCURATOR_ADDON_PASS external tint, replace one side, reject tinted glass");
            }
            case 50 -> commands(mc, "gamemode creative @a", "clear @a", "tp @a 8.5 78 12.5 180 0",
                    "setblock 8 79 8 ic2:tin_ore", give("obscurator[custom_data={ic2Charge:19999}]"));
            case 51 -> {
                if (!player.isCreative() || !key(mc,LAMP).equals("ic2:tin_ore")
                        || data.getIntOr("ic2Charge",-1)!=19999) return false;
                mc.options.keyShift.setDown(true);
            }
            case 53 -> {
                if (Sample.read(player.getMainHandItem())!=null || data.getIntOr("ic2Charge",-1)!=19999)
                    throw new IllegalStateException("Creative scan below threshold");
                commands(mc,give("obscurator[custom_data={ic2Charge:20000}]"));
            }
            case 55 -> {
                tin=Sample.read(player.getMainHandItem());
                if (tin==null) return false;
                if (!tin.state().equals(mc.level.getBlockState(LAMP)) || tin.side()!=Direction.SOUTH
                        || data.getIntOr("ic2Charge",-1)!=20000) throw new IllegalStateException("Creative scan "+data);
                mc.options.keyShift.setDown(false);
            }
            case 56,65 -> {
                if (player.isShiftKeyDown()) return false;
                click(mc,LAMP.west());
            }
            case 57 -> {
                if (!(mc.level.getBlockEntity(LAMP.west()) instanceof WallEntity wall)
                        || !tin.equals(wall.skins().sides().get(Direction.SOUTH))) return false;
                if (data.getIntOr("ic2Charge",-1)!=20000) throw new IllegalStateException("Creative print "+data);
                commands(mc,give("obscurator[custom_data={ic2Charge:4999,ic2Surface:4}]"));
            }
            case 58,60 -> {
                if (data.getIntOr("ic2Surface",-1)!=4 || data.getIntOr("ic2Charge",-1)!=(step==58?4999:5000))
                    return false;
                click(mc,LAMP.west());
            }
            case 59 -> {
                if (!(mc.level.getBlockEntity(LAMP.west()) instanceof WallEntity wall)
                        || !tin.equals(wall.skins().sides().get(Direction.SOUTH)) || data.getIntOr("ic2Charge",-1)!=4999)
                    throw new IllegalStateException("Creative print below threshold "+data);
                commands(mc,give("obscurator[custom_data={ic2Charge:5000,ic2Surface:4}]"));
            }
            case 61 -> {
                var sample=Sample.read(player.getMainHandItem());
                if (sample==null || !(mc.level.getBlockEntity(LAMP.west()) instanceof WallEntity wall)
                        || !sample.equals(wall.skins().sides().get(Direction.SOUTH))) return false;
                if (data.getIntOr("ic2Charge",-1)!=5000) throw new IllegalStateException("Creative print at threshold");
                commands(mc,"gamemode survival @a",give("obscurator[custom_data={ic2Charge:20000}]"),
                        "item replace entity @a armor.chest with ic2:advanced_batpack[custom_data={ic2Charge:120000}]");
            }
            case 62 -> {
                // A worn pack transfers EU only on use. Wait for both inventory updates.
                if (player.isCreative() || Sample.read(player.getMainHandItem())!=null
                        || EnergizedItem.charge(player.getItemBySlot(EquipmentSlot.CHEST))!=120000
                        || data.getIntOr("ic2Charge",-1)!=20000) return false;
                mc.options.keyShift.setDown(true);
            }
            case 64 -> {
                if (!tin.equals(Sample.read(player.getMainHandItem())) || data.getIntOr("ic2Charge",-1)!=100000
                        || EnergizedItem.charge(player.getItemBySlot(EquipmentSlot.CHEST))!=20000) return false;
                mc.options.keyShift.setDown(false);
            }
            case 66 -> {
                if (!(mc.level.getBlockEntity(LAMP.west()) instanceof WallEntity wall)
                        || !tin.equals(wall.skins().sides().get(Direction.SOUTH))
                        || !grass.equals(wall.skins().sides().get(Direction.EAST))
                        || data.getIntOr("ic2Charge",-1)!=100000
                        || EnergizedItem.charge(player.getItemBySlot(EquipmentSlot.CHEST))!=15000) return false;
                System.out.println("IC2_OBSCURATOR_CHARGE_PASS creative thresholds 19999/20000, 4999/5000, survival pack 15000");
                tooltip(mc,"100 k/100 k EU");
                commands(mc,"clear @a","fill 4 78 4 12 86 9 air","setblock 8 79 8 ic2:wind_kinetic_generator[facing=north]",
                        "setblock 9 79 7 stone", give("wind_meter[custom_data={ic2Charge:150}]"));
            }
            case 67 -> {
                if (!hand.equals("ic2:wind_meter") || data.getIntOr("ic2Charge",-1)!=150
                        || !key(mc,LAMP).equals("ic2:wind_kinetic_generator")) return false;
                tooltip(mc,"150 /10 k EU");
                tooltip(mc,Component.translatable("ic2.wind_meter.tooltipA").getString());
                tooltip(mc,Component.translatable("ic2.wind_meter.tooltipB").getString());
                click(mc,LAMP);
            }
            case 68 -> {
                if (data.getIntOr("ic2Charge",-1)!=150 || mc.gui.screen()!=null)
                    throw new IllegalStateException("Reading without rotor consumed EU or opened a menu");
                commands(mc,"item replace block 8 79 8 container.0 with ic2:rotor_wood");
            }
            case 69,71 -> click(mc,LAMP);
            case 70 -> {
                if (data.getIntOr("ic2Charge",-1)!=150 || mc.gui.screen()!=null)
                    throw new IllegalStateException("Reading a blocked rotor consumed EU or opened a menu");
                commands(mc,"fill 4 77 7 12 81 7 air");
            }
            case 72 -> {
                if (data.getIntOr("ic2Charge",-1)!=100 || mc.gui.screen()!=null) return false;
                commands(mc,"setblock 8 79 8 ic2:wind_generator");
            }
            case 73 -> {
                if (!key(mc,LAMP).equals("ic2:wind_generator")) return false;
                click(mc,LAMP);
            }
            case 74 -> {
                if (data.getIntOr("ic2Charge",-1)!=50 || mc.gui.screen()!=null) return false;
                tooltip(mc,"50 /10 k EU");
                mc.gameMode.useItem(player,MAIN_HAND);
            }
            case 75 -> {
                if (data.getIntOr("ic2Charge",0)!=0 || !hand.equals("ic2:wind_meter")) return false;
                tooltip(mc,"0 /10 k EU");
                System.out.println("IC2_WIND_METER_PASS rotor missing, blocked, free, generator, air and tooltips");
            }
            default -> throw new IllegalStateException("Construction step "+step);
        }
        return true;
    }

    boolean tick(Minecraft mc) throws Exception {
        if (mode==null) {
            mode=Arrays.stream(mc.options.keyMappings).filter(k->k.getName().equals("key.ic2.mode")).findFirst().orElseThrow();
            focused=mc.isWindowActive();
            focus=Window.class.getDeclaredMethod("onFocus",boolean.class);
            focus.setAccessible(true);
        }
        try {
            if (!mc.isWindowActive()) focus.invoke(mc.getWindow(),true);
            if (delay>0) { delay--; return false; }
            if (++retry>80) throw new IllegalStateException("Timeout at construction "+step+" "+tag(mc));
            if (!advance(mc)) return false;
            System.out.println("IC2_BUILDING_STEP "+step);
            delay=step==68 || step==70 ? 44 : step==0 || step==17 || step==25 ? 22 : 8;
            retry=0;
            if (++step==41 && !SamplePanel.ENABLED) step=50;
            if (step<76) return false;
        } catch (Throwable error) {
            mc.options.keyShift.setDown(false);
            mode.setDown(false);
            if (!focused) focus.invoke(mc.getWindow(),false);
            throw error;
        }
        mode.setDown(false);
        if (!focused) focus.invoke(mc.getWindow(),false);
        return true;
    }
}


/** An actual foreign block, restricted to an explicitly opted-in single-player test. */
final class SamplePanel {
    static final boolean ENABLED = Boolean.getBoolean("ic2.runProbe") && Boolean.getBoolean("ic2.construction")
            && Boolean.getBoolean("ic2.samplePanel") && System.getProperty("ic2.peers") == null
            && java.nio.file.Files.isRegularFile(java.nio.file.Path.of("ic2-local-probe"));
    static final Identifier ID = Identifier.parse("ic2probe:sample_panel");
    static final int TINT = 0xff28c4bb;
    static Block block;

    static Block create() {
        var key = ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, ID);
        return block = new Block(BlockBehaviour.Properties.of().setId(key));
    }
}
