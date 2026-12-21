package ic2probe;

import com.mojang.blaze3d.platform.Window;
import ic2.port.energy.EnergizedItem;
import ic2.port.equipment.Controls;
import ic2.port.handheld.HandheldScreen;
import ic2.port.mining.LaserProjectile;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static ic2probe.UXProbe.commands;
import static ic2probe.UXProbe.screenshot;
import static net.minecraft.world.InteractionHand.MAIN_HAND;

/** Real key binding, right clicks, projectile tracking, sound events and scanner data in IC2Review. */
final class MiningSurvey {
    private enum Step { START, PREPARE, PRESS, MODE, FIRE, FLYING, FREEZE, SIDE_VIEW, RESULT, WRAP,
                        RETURN, SCAN, READ, CLOSE, SWAP, DONE }

    private static final BlockPos SHORT = new BlockPos(8, 79, 10);
    private static final int[] COST = {1250, 100, 5000, 3000, 2500, 10000, 5000, 3000};
    private static final String[] SOUNDS = {"", "_low_focus", "_long_range", "", "", "_scatter", "_explosive", "_scatter"};
    private static final String SOUND = "tools/mining_laser/mining_laser";
    private static final String START = "tp @a 8.5 78 13.5 180 0";
    private final List<String> heard = new ArrayList<>();
    private int scanSounds;
    private boolean advanced;
    private final SoundEventListener listener = (sound, event, range, loaded) -> {
        var id = sound.getIdentifier();
        if (id.getNamespace().equals("ic2") && id.getPath().startsWith(SOUND)) {
            heard.add(id.getPath());
            System.out.println("IC2_LASER_SOUND " + id + " loaded=" + loaded);
        } else if (id.toString().equals("ic2:tools/odscanner")) {
            scanSounds++;
            System.out.println("IC2_SCANNER_SOUND " + id + " loaded=" + loaded);
        }
    };

    private int mode, waiting, delay, charge = 100000;
    private Step step = Step.START;
    private Method focus;
    private KeyMapping key;
    private boolean focused, frozen;
    private double firstZ;
    private int longRangeId;

    private static int mode(Minecraft mc) {
        return mc.player.getMainHandItem().getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                .copyTag().getIntOr("ic2Mode", 0);
    }
    private static int charge(Minecraft mc) { return EnergizedItem.charge(mc.player.getMainHandItem()); }
    private static List<LaserProjectile> beams(Minecraft mc) {
        var shots = new ArrayList<LaserProjectile>();
        for (var entity : mc.level.entitiesForRendering()) if (entity instanceof LaserProjectile shot && !shot.isRemoved())
            shots.add(shot);
        return shots;
    }

    private void prepare(Minecraft mc) {
        // Only test terrain and the camera are changed with commands. All EU use and mode changes
        // go through the same hotbar item, on both sides of the integrated connection.
        commands(mc, START, "fill 4 78 1 12 84 12 air");
        switch (mode) {
            case 0, 1 -> commands(mc, "fill 8 79 9 8 79 10 stone");
            case 2 -> commands(mc, "setblock 8 79 -14 stone");
            case 3 -> commands(mc, "setblock 8 78 10 stone", "setblock 8 79 10 bedrock");
            case 4 -> commands(mc, "setblock 8 78 10 stone", "setblock 8 79 10 sand");
            case 5 -> commands(mc, "fill 4 78 1 12 82 1 stone");
            case 6 -> commands(mc, "setblock 8 79 -6 stone");
            case 7 -> commands(mc, "fill 6 78 9 10 81 9 bedrock", "fill 7 78 10 9 80 10 stone");
        }
    }

    private boolean result(Minecraft mc) {
        var level = mc.level;
        return switch (mode) {
            case 0 -> level.isEmptyBlock(SHORT) && level.isEmptyBlock(SHORT.north());
            case 1 -> level.isEmptyBlock(SHORT) && level.getBlockState(SHORT.north()).is(Blocks.STONE);
            case 2 -> level.isEmptyBlock(new BlockPos(8, 79, -14));
            case 3 -> level.isEmptyBlock(SHORT.below()) && level.getBlockState(SHORT).is(Blocks.BEDROCK);
            case 4 -> level.getBlockState(SHORT).is(Blocks.GLASS);
            case 5 -> level.isEmptyBlock(new BlockPos(8, 79, 1));
            case 6 -> level.isEmptyBlock(new BlockPos(8, 79, -6));
            case 7 -> BlockPos.betweenClosedStream(7, 78, 10, 9, 80, 10).allMatch(level::isEmptyBlock)
                    && level.getBlockState(SHORT.north()).is(Blocks.BEDROCK);
            default -> throw new IllegalStateException();
        };
    }

    private void next(Step next, int pause) {
        if (step.ordinal() < Step.SCAN.ordinal()) System.out.println("IC2_LASER_STEP " + mode + " " + step + " EU=" + charge);
        waiting = 0;
        delay = pause;
        step = next;
    }

    private boolean hasScannerResults(Minecraft mc) throws Exception {
        if (!(mc.gui.screen() instanceof HandheldScreen<?>)) return false;
        var menu = mc.player.containerMenu;
        var display = menu.getClass().getDeclaredMethod("display", int.class);
        var count = menu.getClass().getDeclaredMethod("count", int.class);
        display.setAccessible(true);
        count.setAccessible(true);
        var observed = new ArrayList<String>();
        for (int i = 0; i < 10; i++) {
            int amount = (Integer)count.invoke(menu, i);
            if (amount <= 0) continue;
            var stack = (ItemStack)display.invoke(menu, i);
            observed.add(amount + "x " + BuiltInRegistries.ITEM.getKey(stack.getItem()));
        }
        if (observed.isEmpty()) return false;
        var expected = new ArrayList<>(List.of("3x ic2:tin_ore", "2x minecraft:diamond_ore"));
        if (advanced) expected.addFirst("4x ic2:uranium_ore");
        if (!observed.equals(expected)) throw new IllegalStateException("Incorrect scanner data " + observed);
        System.out.println("IC2_SCANNER_RESULTS " + observed);
        return true;
    }

    private void advance(Minecraft mc) throws Exception {
        switch (step) {
            case START -> {
                mc.getSoundManager().addListener(listener);
                commands(mc, "gamemode survival @a", "time set noon", "weather clear", "clear @a",
                        "fill 1 78 -21 15 86 15 air", "fill 1 77 -21 15 77 15 smooth_stone", START,
                        "item replace entity @a weapon.mainhand with ic2:mining_laser[custom_data={ic2Charge:100000}]");
                next(Step.PREPARE, 22);
            }
            case PREPARE -> {
                if (!BuiltInRegistries.ITEM.getKey(mc.player.getMainHandItem().getItem()).getPath().equals("mining_laser")
                        || charge(mc) != charge || !beams(mc).isEmpty()) return;
                prepare(mc);
                if (mode == 0) next(Step.FIRE, 6);
                else { key.setDown(true); next(Step.PRESS, 6); }
            }
            case PRESS -> {
                if (!Controls.mode(mc.player)) return;
                mc.gameMode.useItem(mc.player, MAIN_HAND);
                next(Step.MODE, 3);
            }
            case MODE -> {
                if (mode(mc) != mode) return;
                if (charge(mc) != charge) throw new IllegalStateException("Energy spent switching modes");
                key.setDown(false);
                next(Step.FIRE, 6);
            }
            case FIRE -> {
                if (Controls.mode(mc.player) || mode(mc) != mode) return;
                if (mode == 3 || mode == 7) {
                    var target = mode == 3 ? SHORT.below() : SHORT;
                    var hit = new BlockHitResult(Vec3.atCenterOf(target).add(0, 0, .5), Direction.SOUTH, target, false);
                    mc.gameMode.useItemOn(mc.player, MAIN_HAND, hit);
                } else mc.gameMode.useItem(mc.player, MAIN_HAND);
                charge -= COST[mode];
                next(mode == 2 || mode == 5 ? Step.FLYING : Step.RESULT, 0);
            }
            case FLYING -> {
                var shots = beams(mc);
                if (shots.size() != (mode == 2 ? 1 : 25)) return;
                var directions = new HashSet<Vec3>();
                for (var beam : shots) {
                    if (!mc.getEntityRenderDispatcher().getRenderer(beam).getClass().getSimpleName().equals("LaserRenderer")
                            || Math.abs(beam.getDeltaMovement().length() - 1) > .01)
                        throw new IllegalStateException("Wrong laser renderer or velocity " + beam.getDeltaMovement());
                    directions.add(beam.getDeltaMovement());
                }
                if (directions.size() != shots.size()) throw new IllegalStateException("Repeated direction");
                longRangeId = shots.getFirst().getId();
                firstZ = shots.getFirst().getZ();
                frozen = true;
                commands(mc, "tick freeze");
                next(Step.FREEZE, 5);
            }
            case FREEZE -> {
                if (!mc.level.tickRateManager().isFrozen()) return;
                if (mode == 2) {
                    var shot = mc.level.getEntity(longRangeId);
                    if (shot == null) throw new IllegalStateException("No tracked laser");
                    if (shot.getZ() >= firstZ) {
                        commands(mc, "tick step 1");
                        delay = 4;
                        return;
                    }
                    commands(mc, String.format(Locale.ROOT, "tp @a 11.5 78 %.5f 90 3", shot.getZ()));
                }
                next(Step.SIDE_VIEW, 10);
            }
            case SIDE_VIEW -> {
                if (beams(mc).isEmpty()) throw new IllegalStateException("Shot disappeared during inspection");
                screenshot(mc, mode == 2 ? "mining-flight" : "mining-scatter");
                commands(mc, START, "tick unfreeze");
                frozen = false;
                next(Step.RESULT, 6);
            }
            case RESULT -> {
                if (charge(mc) != charge || heard.size() < mode + 1 || !beams(mc).isEmpty() || !result(mc)) return;
                if (heard.size() != mode + 1 || !heard.get(mode).equals(SOUND + SOUNDS[mode]))
                    throw new IllegalStateException("Wrong laser sounds " + heard);
                if (mode == 4 || mode == 7) screenshot(mc, mode == 4 ? "mining-heat" : "mining-3x3");
                if (++mode < COST.length) next(Step.PREPARE, 4);
                else { key.setDown(true); next(Step.WRAP, 6); }
            }
            case WRAP -> {
                if (!Controls.mode(mc.player)) return;
                mc.gameMode.useItem(mc.player, MAIN_HAND);
                next(Step.RETURN, 5);
            }
            case RETURN -> {
                if (mode(mc) != 0 || charge(mc) != 70150 || heard.size() != COST.length) return;
                key.setDown(false);
                // Ranges are inclusive cubes. The lead ore at +13 must stay hidden even to the OV.
                commands(mc, "fill 1 78 1 15 92 15 air", "fill 1 77 1 15 77 15 smooth_stone",
                        "tp @a 8.5 78 8.5 180 0", "fill 2 79 7 2 79 9 ic2:tin_ore",
                        "fill 8 84 6 8 84 7 diamond_ore", "fill 8 90 6 8 90 9 ic2:uranium_ore",
                        "setblock 8 91 8 ic2:lead_ore", "item replace entity @a weapon.mainhand with ic2:scanner[custom_data={ic2Charge:500}]");
                next(Step.SCAN, 10);
            }
            case SCAN -> {
                if (mc.gui.screen() != null || charge(mc) != 500) return;
                mc.gameMode.useItem(mc.player, MAIN_HAND);
                next(Step.READ, 10);
            }
            case READ -> {
                if (scanSounds != (advanced ? 2 : 1) || !hasScannerResults(mc)) return;
                screenshot(mc, advanced ? "mining-ov" : "mining-od");
                next(Step.CLOSE, 4);
            }
            case CLOSE -> {
                mc.player.closeContainer();
                if (charge(mc) != (advanced ? 250 : 450))
                    throw new IllegalStateException("Incorrect scanner charge " + charge(mc));
                if (!advanced) {
                    next(Step.SWAP, 8);
                    return;
                }
                next(Step.DONE, 5);
            }
            case SWAP -> {
                // Wait until the server releases the held-slot lock before replacing the instrument.
                if (mc.gui.screen() != null || mc.player.containerMenu != mc.player.inventoryMenu) return;
                advanced = true;
                commands(mc, "item replace entity @a weapon.mainhand with ic2:advanced_scanner[custom_data={ic2Charge:500}]");
                next(Step.SCAN, 10);
            }
            case DONE -> {}
        }
    }

    private void cleanup(Minecraft mc) throws Exception {
        if (frozen) commands(mc, "tick unfreeze");
        key.setDown(false);
        mc.getSoundManager().removeListener(listener);
        if (!focused) focus.invoke(mc.getWindow(), false);
    }

    boolean tick(Minecraft mc) throws Exception {
        if (key == null) {
            key = Arrays.stream(mc.options.keyMappings).filter(k -> k.getName().equals("key.ic2.mode")).findFirst().orElseThrow();
            focused = mc.isWindowActive();
            focus = Window.class.getDeclaredMethod("onFocus", boolean.class);
            focus.setAccessible(true);
        }
        try {
            if (!mc.isWindowActive()) focus.invoke(mc.getWindow(), true);
            if (delay > 0) { delay--; return false; }
            if (++waiting > 130) throw new IllegalStateException("Mining " + mode + " " + step
                    + " observed mode=" + mode(mc) + " EU=" + charge(mc) + " beams=" + beams(mc).size()
                    + " sounds=" + heard + " target=" + mc.level.getBlockState(SHORT) + " scanner sounds=" + scanSounds);
            if (step != Step.DONE) { advance(mc); return false; }
            if (mc.gui.screen() != null || charge(mc) != 250 || scanSounds != 2) return false;
            cleanup(mc);
            return true;
        } catch (Throwable error) {
            cleanup(mc);
            throw error;
        }
    }
}
