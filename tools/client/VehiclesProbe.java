package ic2probe;

import com.mojang.blaze3d.platform.Window;
import ic2.port.energy.EnergizedItem;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static ic2probe.UXProbe.commands;
import static ic2probe.UXProbe.screenshot;
import static net.minecraft.world.InteractionHand.MAIN_HAND;

/** Test only. UXProbe restricts this to the disposable, single-player IC2Review save. */
final class VehiclesProbe {
    private static final Identifier PADDLE = SoundEvents.BOAT_PADDLE_WATER.location();
    private static final Identifier THROW = SoundEvents.ARROW_SHOOT.location();
    private static final Identifier PRIME = SoundEvents.TNT_PRIMED.location();
    private static final Identifier BLAST = SoundEvents.GENERIC_EXPLODE.value().location();
    private static final Identifier REMOTE = Identifier.fromNamespaceAndPath("ic2", "tools/dynamiteomote");
    private static final Set<Identifier> EXPECTED = Set.of(PADDLE, THROW, PRIME, BLAST, REMOTE);
    private static final BlockPos FLOOR = new BlockPos(8, 78, 6);
    private static final BlockPos WALL = new BlockPos(9, 78, 6);

    private final StringBuilder report = new StringBuilder("frame\tx\ty\tz\tspeed\tyaw\teu\n");
    private final Map<Identifier, Integer> sounds = new HashMap<>();
    private final SoundEventListener listener = (instance, event, range, loaded) -> {
        var id = instance.getIdentifier();
        if (EXPECTED.contains(id)) {
            sounds.merge(id, 1, Integer::sum);
            System.out.println("IC2_VEHICLE_SOUND " + id + " loaded=" + loaded);
        }
    };
    private int step, delay, retries, release, remaining;
    private double start, slow, initialYaw;
    private Vec3 stuck;
    private CameraType camera;
    private boolean focused, batteryGiven;
    private Method focus;
    private KeyMapping held;

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException("Vehicles " + message);
    }
    private static String hand(Minecraft mc) {
        return BuiltInRegistries.ITEM.getKey(mc.player.getMainHandItem().getItem()).toString();
    }
    private static int eu(Minecraft mc) {
        return EnergizedItem.charge(mc.player.getItemBySlot(EquipmentSlot.CHEST));
    }
    private static int links(Minecraft mc) {
        var tag = mc.player.getMainHandItem().getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                .copyTag().getCompoundOrEmpty("ic2DynamiteLinks");
        return tag.getLongArray("minecraft:overworld").map(data -> data.length / 2).orElse(0);
    }
    private static Entity find(Minecraft mc, String name) {
        // The review map already displays a separate row of three boats at Y=64.
        for (var entity : mc.level.entitiesForRendering())
            if (entity.getY() >= 76 && BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().equals("ic2:" + name)) return entity;
        return null;
    }
    private static void click(Minecraft mc, BlockPos pos, Direction side) {
        var shape = mc.level.getBlockState(pos).getShape(mc.level, pos).bounds().move(pos);
        var surface = side == Direction.SOUTH ? shape.getCenter().with(Direction.Axis.Z, shape.maxZ)
                : shape.getCenter().with(Direction.Axis.Y, shape.maxY);
        var hit = new BlockHitResult(surface, side, pos, false);
        check(mc.gameMode.useItemOn(mc.player, MAIN_HAND, hit).consumesAction(), "click " + pos + " / " + hand(mc));
    }
    private static boolean charge(Minecraft mc, BlockPos pos, boolean linked) {
        var state = mc.level.getBlockState(pos);
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals("ic2:dynamite")
                && state.getProperties().stream().anyMatch(p -> p.getName().equals("linked") && state.getValue(p).equals(linked));
    }
    private static String give(String id) { return "item replace entity @a weapon.mainhand with ic2:" + id; }
    private static void use(Minecraft mc) {
        check(mc.gameMode.useItem(mc.player, MAIN_HAND).consumesAction(), "use " + hand(mc));
    }
    private static void ride(Minecraft mc, Entity boat) {
        check(mc.gameMode.interact(mc.player, boat, new EntityHitResult(boat), MAIN_HAND).consumesAction(), "mount");
    }
    private void press(KeyMapping key, int ticks) {
        release();
        held = key;
        key.setDown(true);
        release = ticks;
    }
    private void release() {
        if (held != null) held.setDown(false);
        held = null;
        release = 0;
    }
    private void capture(Minecraft mc, String frame, Entity entity) {
        report.append(frame).append('\t').append(entity.getX()).append('\t').append(entity.getY())
                .append('\t').append(entity.getZ()).append('\t').append(entity.getDeltaMovement().horizontalDistance())
                .append('\t').append(entity.getYRot()).append('\t').append(eu(mc)).append('\n');
        screenshot(mc, "vehicles-" + frame);
    }
    private void finish(Minecraft mc) throws Exception {
        release();
        mc.getSoundManager().removeListener(listener);
        if (camera != null) mc.options.setCameraType(camera);
        if (focus != null) focus.invoke(mc.getWindow(), focused);
        Files.writeString(Path.of("vehicles-observed.tsv"), report);
    }

    boolean tick(Minecraft mc) throws Exception {
        try {
            if (focus == null) {
                camera = mc.options.getCameraType();
                focused = mc.isWindowActive();
                focus = Window.class.getDeclaredMethod("onFocus", boolean.class);
                focus.setAccessible(true);
                mc.getSoundManager().addListener(listener);
            }
            if (!mc.isWindowActive()) focus.invoke(mc.getWindow(), true);
            if (release > 0 && --release == 0) release();
            if (delay > 0) { delay--; return false; }
            if (++retries > 100) throw new IllegalStateException("Vehicles timeout " + step
                    + " hand=" + hand(mc) + " player=" + mc.player.position() + " EU=" + eu(mc) + " sounds=" + sounds);
            if (!advance(mc)) return false;
            System.out.println("IC2_VEHICLES_STEP " + step + " EU=" + eu(mc) + " pos=" + mc.player.position());
            retries = 0;
            if (step++ == 30) {
                finish(mc);
                System.out.println("IC2_VEHICLES_PASS placement, controls, energy, lava, hulls, remote, impacts, fuses " + sounds);
                return true;
            }
            return false;
        } catch (Throwable error) {
            finish(mc);
            throw error;
        }
    }

    private boolean advance(Minecraft mc) {
        var player = mc.player;
        var boat = player.getVehicle() instanceof AbstractBoat b ? b : null;
        int pause = 6;
        switch (step) {
            case 0 -> {
                commands(mc, "time set day", "weather clear", "gamemode survival @a", "clear @a", "effect clear @a",
                        "fill 1 77 1 31 88 14 air", "fill 1 76 1 31 77 14 stone", "fill 2 77 2 30 77 7 water",
                        "fill 2 77 9 30 77 13 lava", "tp @a 4.5 78 1.5 0 36", give("electric_boat"));
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                pause = 16;
            }
            case 1 -> {
                if (!hand(mc).equals("ic2:electric_boat") || !player.onGround()) return false;
                player.setYRot(0);
                player.setYHeadRot(0);
                player.setXRot(36);
                System.out.println("IC2_VEHICLE_LAUNCH yaw=" + player.getYRot() + " pitch=" + player.getXRot());
                use(mc);
                pause = 12;
            }
            case 2 -> {
                var placed = find(mc, "electric_boat");
                if (placed == null || !player.getMainHandItem().isEmpty()) return false;
                capture(mc, "placed", placed);
                System.out.println("IC2_VEHICLE_PLACED " + placed.position() + " yaw=" + placed.getYRot()
                        + " player=" + player.getYRot() + " age=" + placed.tickCount);
                check(placed.getYRot() == -90 || placed.getYRot() == 270, "launch angle " + placed.getYRot());
                ride(mc, placed);
            }
            case 3 -> {
                if (boat == null) return false;
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                player.setYRot(-90);
                player.setXRot(16);
                start = boat.getX();
                press(mc.options.keyUp, 25);
                pause = 20;
            }
            case 4 -> {
                check(boat != null && boat.getPaddleState(0) && boat.getPaddleState(1), "forward paddles");
                slow = boat.getX() - start;
                check(slow > .55 && slow < 2.4, "unpowered travel " + slow);
                check(boat.getRowingTime(0, 1) > .45F && boat.getRowingTime(0, 1) < 1.1F,
                        "stroke phase " + boat.getRowingTime(0, 1));
                capture(mc, "paddles", boat);
                release();
                pause = 10;
            }
            case 5 -> {
                if (!batteryGiven) {
                    // Wait for the release packet before equipping an external source.
                    batteryGiven = true;
                    commands(mc, "item replace entity @a armor.chest with ic2:batpack[custom_data={ic2Charge:600}]");
                    return false;
                }
                if (eu(mc) != 600 || boat == null) return false;
                start = boat.getX();
                press(mc.options.keyUp, 24);
                pause = 20;
            }
            case 6 -> {
                check(boat != null && boat.getX() - start > slow * 3 && boat.getDeltaMovement().horizontalDistance() > .30,
                        "powered travel " + (boat == null ? "dismounted" : boat.getX() - start));
                check(eu(mc) > 0 && eu(mc) < 600 && eu(mc) % 4 == 0, "motor EU " + eu(mc));
                capture(mc, "powered", boat);
                pause = 12;
            }
            case 7 -> {
                remaining = eu(mc);
                initialYaw = boat.getYRot();
                press(mc.options.keyRight, 7);
                pause = 4;
            }
            case 8 -> {
                check(boat.getYRot() > initialYaw && boat.getPaddleState(0) && !boat.getPaddleState(1), "right paddle");
                check(eu(mc) == remaining, "turning consumed EU");
                press(mc.options.keyDown, 8);
                pause = 10;
            }
            case 9 -> {
                check(eu(mc) == remaining && sounds.containsKey(PADDLE), "reverse EU or paddle sound");
                press(mc.options.keyShift, 3);
            }
            case 10 -> {
                if (boat != null) return false;
                commands(mc, "kill @e[type=ic2:electric_boat,x=1,y=76,z=1,dx=30,dy=12,dz=13]", "tp @a 4.5 78 8.5 0 32",
                        "summon ic2:electric_boat 4.5 78 10.5 {Rotation:[-90f,0f]}");
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                pause = 15;
            }
            case 11 -> {
                var placed = find(mc, "electric_boat");
                if (placed == null || placed.getZ() < 9) return false;
                ride(mc, placed);
            }
            case 12 -> {
                if (boat == null) return false;
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                player.setYRot(-90);
                player.setXRot(20);
                start = boat.getX();
                press(mc.options.keyUp, 22);
                pause = 18;
            }
            case 13 -> {
                check(boat != null && boat.getX() - start > 3 && boat.getY() > 77.2 && boat.getY() < 77.9,
                        "lava motion " + (boat == null ? "dismounted" : boat.position()));
                check(!boat.isUnderWater() && !player.isOnFire() && player.getHealth() == player.getMaxHealth()
                        && eu(mc) < remaining, "lava protection / battery " + player.getHealth());
                capture(mc, "lava", boat);
            }
            case 14 -> {
                commands(mc, "ride @p dismount", "tp @a 15.5 78 8.5 180 15", "kill @e[type=ic2:electric_boat,x=1,y=76,z=1,dx=30,dy=12,dz=13]",
                        "summon ic2:rubber_boat 12.5 78 3.5", "summon ic2:carbon_boat 15.5 78 3.5",
                        "summon ic2:electric_boat 18.5 78 3.5");
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                pause = 18;
            }
            case 15 -> {
                for (String name : new String[]{"rubber_boat", "carbon_boat", "electric_boat"})
                    if (find(mc, name) == null) return false;
                capture(mc, "hulls", player);
            }
            case 16 -> {
                commands(mc, "kill @e[type=ic2:rubber_boat,x=1,y=76,z=1,dx=30,dy=12,dz=13]", "kill @e[type=ic2:carbon_boat,x=1,y=76,z=1,dx=30,dy=12,dz=13]",
                        "kill @e[type=ic2:electric_boat,x=1,y=76,z=1,dx=30,dy=12,dz=13]", "fill 4 77 2 12 77 11 stone", "fill 5 78 5 11 81 5 stone",
                        "tp @a 8.5 78 9.5 180 24", "clear @a", give("dynamite 2"));
                pause = 12;
            }
            case 17 -> {
                if (!hand(mc).equals("ic2:dynamite")) return false;
                click(mc, FLOOR.below(), Direction.UP);
            }
            case 18 -> {
                if (!charge(mc, FLOOR, false) || player.getMainHandItem().getCount() != 1) return false;
                click(mc, WALL.north(), Direction.SOUTH);
            }
            case 19 -> {
                if (!charge(mc, WALL, false) || !player.getMainHandItem().isEmpty()) return false;
                capture(mc, "charges", player);
                commands(mc, give("remote"));
            }
            case 20 -> {
                if (!hand(mc).equals("ic2:remote")) return false;
                click(mc, FLOOR, Direction.SOUTH);
            }
            case 21 -> {
                if (!charge(mc, FLOOR, true) || links(mc) != 1) return false;
                click(mc, WALL, Direction.SOUTH);
            }
            case 22 -> {
                if (!charge(mc, WALL, true) || links(mc) != 2) return false;
                capture(mc, "linked", player);
                player.setXRot(-50);
                use(mc);
                player.setXRot(24);
                pause = 4;
            }
            case 23 -> {
                var shot = find(mc, "dynamite_sticky");
                if (shot == null || links(mc) != 0 || !mc.level.isEmptyBlock(WALL) || !mc.level.isEmptyBlock(FLOOR))
                    return false;
                capture(mc, "primed", shot);
                pause = 24;
            }
            case 24 -> {
                if (find(mc, "dynamite_sticky") != null || !sounds.containsKey(BLAST)) return false;
                check(sounds.getOrDefault(REMOTE, 0) == 1 && sounds.getOrDefault(PRIME, 0) == 2, "remote audio " + sounds);
                commands(mc, "fill 4 78 2 12 82 8 air", "fill 4 77 2 12 77 9 obsidian",
                        "fill 5 78 4 11 82 4 obsidian", "tp @a 8.5 78 9.5 180 0", give("dynamite_sticky"));
            }
            case 25 -> {
                if (!hand(mc).equals("ic2:dynamite_sticky")) return false;
                use(mc);
                pause = 9;
            }
            case 26 -> {
                var shot = find(mc, "dynamite_sticky");
                if (shot == null || !player.getMainHandItem().isEmpty()) return false;
                check(Math.abs(shot.getZ() - 5.05) < .02, "sticky contact " + shot.position());
                stuck = shot.position();
                capture(mc, "adhesive", shot);
                commands(mc, give("dynamite"));
                pause = 5;
            }
            case 27 -> {
                var shot = find(mc, "dynamite_sticky");
                check(shot != null && shot.position().distanceTo(stuck) < .001, "sticky drift");
                if (!hand(mc).equals("ic2:dynamite")) return false;
                use(mc);
                pause = 2;
            }
            case 28 -> {
                var shot = find(mc, "dynamite");
                if (shot == null || !player.getMainHandItem().isEmpty()) return false;
                capture(mc, "thrown", shot);
                pause = 22;
            }
            case 29 -> {
                check(find(mc, "dynamite") != null && find(mc, "dynamite_sticky") == null, "contact fuse");
                check(sounds.getOrDefault(THROW, 0) == 2, "throw sounds " + sounds);
                pause = 89;
            }
            case 30 -> {
                if (find(mc, "dynamite") != null || sounds.getOrDefault(BLAST, 0) < 4) return false;
                check(sounds.keySet().containsAll(EXPECTED), "missing sound " + sounds);
            }
        }
        delay = pause;
        return true;
    }
}
