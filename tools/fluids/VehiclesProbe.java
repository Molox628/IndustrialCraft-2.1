package ic2test.cells;

import com.mojang.authlib.GameProfile;
import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.ExplosionEvent.Detonate;
import dev.architectury.event.events.common.ExplosionEvent.Pre;
import ic2.api.event.ExplosionEvent;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import static net.minecraft.world.InteractionHand.MAIN_HAND;

/** Real item hooks, vehicle ticks, saves and cancellable point explosions in a disposable server world. */
final class VehiclesProbe extends Player {
    private static final BlockPos P = new BlockPos(8, 106, 8);
    private static final AABB ZONE = new AABB(P).inflate(5);
    private final ServerLevel world;
    private GameType mode = GameType.SURVIVAL;
    private boolean allowed = true, warned;

    private VehiclesProbe(ServerLevel level) {
        super(level, new GameProfile(UUID.randomUUID(), "VehicleTester"));
        world = level;
    }

    @Override public GameType gameMode() { return mode; }
    @Override public void sendOverlayMessage(Component text) { warned = true; }
    @Override public boolean mayUseItemAt(BlockPos pos, Direction direction, ItemStack stack) {
        return allowed && super.mayUseItemAt(pos, direction, stack);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError("Vehicles " + message);
    }

    private static ItemStack item(String name, int count) {
        var id = Identifier.fromNamespaceAndPath("ic2", name);
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(id).orElseThrow(), count);
    }
    private static CompoundTag tag(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }
    private CompoundTag save(Entity entity) {
        var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, world.registryAccess());
        entity.saveWithoutId(output);
        return output.buildResult();
    }
    private InteractionResult use(ItemStack stack) {
        setItemInHand(MAIN_HAND, stack);
        return stack.use(world, this, MAIN_HAND);
    }
    private InteractionResult click(ItemStack stack, BlockPos pos, Direction face) {
        setItemInHand(MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(face, .5), face, pos, false);
        return stack.getItem().useOn(new UseOnContext(this, MAIN_HAND, hit));
    }
    private <T extends Entity> T only(Class<T> kind) {
        var entities = world.getEntitiesOfClass(kind, ZONE);
        check(entities.size() == 1, kind.getSimpleName() + " count " + entities.size());
        return entities.getFirst();
    }
    private LivingEntity pig(double offset) {
        var pig = EntityTypes.PIG.create(world, EntitySpawnReason.COMMAND);
        pig.setPos(Vec3.atCenterOf(P).add(offset, 0, 0));
        pig.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
        pig.setHealth(40);
        check(world.addFreshEntity(pig), "pig");
        return pig;
    }

    private void hulls() {
        world.setBlockAndUpdate(P.below(), Blocks.STONE.defaultBlockState());
        snapTo(8.5, P.getY(), 8.5, 0, 90);
        check(use(item("broken_rubber_boat", 1)) == InteractionResult.PASS, "broken boat launch");
        var denied = item("rubber_boat", 2);
        allowed = false;
        check(use(denied) == InteractionResult.FAIL && denied.getCount() == 2, "protected placement");
        allowed = true;
        check(use(denied) == InteractionResult.PASS && denied.getCount() == 2, "keel on a solid block");
        world.setBlockAndUpdate(P.below(), Blocks.WATER.defaultBlockState());
        world.setBlockAndUpdate(P.east(), Blocks.STONE.defaultBlockState());
        check(use(denied) == InteractionResult.PASS && denied.getCount() == 2, "hull collision");
        world.removeBlock(P.east(), false);
        for (var type : new String[]{"rubber_boat", "carbon_boat", "electric_boat"}) {
            var stack = item(type, 2);
            snapTo(8.5, P.getY(), 8.5, 0, 90);
            check(use(stack).consumesAction() && stack.getCount() == 1, type + " use");
            var boat = only(AbstractBoat.class);
            check(boat.getPickResult().is(stack.getItem()) && boat.getYRot() == -90
                    && boat.position().equals(Vec3.atBottomCenterOf(P)), type + " location / pick");
            var rider = pig(.7);
            check(startRiding(boat) && rider.startRiding(boat), type + " two passengers");
            rider.setRemainingFireTicks(100);
            var pack = item("batpack", 1);
            CustomData.update(DataComponents.CUSTOM_DATA, pack, tag -> tag.putInt("ic2Charge", 11));
            setItemSlot(EquipmentSlot.CHEST, pack);
            boat.setInput(false, false, false, true);
            boat.tick();
            check(tag(pack).getIntOr("ic2Charge", -1) == 11, type + " reverse consumed EU");
            boat.setInput(false, false, true, false);
            for (int i = 0; i < 3; ++i) boat.tick();
            boolean electric = type.equals("electric_boat");
            check(tag(pack).getIntOr("ic2Charge", -1) == (electric ? 3 : 11), type + " motor EU");
            check(rider.isOnFire() != electric, type + " passenger extinguish");
            var armor = item("nano_chestplate", 1);
            CustomData.update(DataComponents.CUSTOM_DATA, armor, tag -> tag.putInt("ic2Charge", 10000));
            setItemSlot(EquipmentSlot.CHEST, armor);
            boat.tick();
            check(tag(armor).getIntOr("ic2Charge", -1) == 10000, "motor drew from non-supplying armor");
            stopRiding();
            rider.discard();
            boat.discard();
        }
        mode = GameType.CREATIVE;
        mode.updatePlayerAbilities(getAbilities());
        snapTo(8.5, P.getY(), 8.5, 180, 90);
        check(use(denied).consumesAction() && denied.getCount() == 2, "creative use");
        only(AbstractBoat.class).discard();
        mode = GameType.SURVIVAL;
        mode.updatePlayerAbilities(getAbilities());
        world.setBlockAndUpdate(P.below(), Blocks.STONE.defaultBlockState());
    }

    private long token(BlockPos pos) {
        return world.getBlockEntity(pos).saveCustomOnly(world.registryAccess()).getLongOr("ic2Link", 0);
    }
    private void remote() {
        snapTo(8.5, P.getY(), 5.5, 0, 0);
        var other = P.east(2);
        world.setBlockAndUpdate(other.south(), Blocks.STONE.defaultBlockState());
        var sticks = item("dynamite", 3);
        var sticky = item("dynamite_sticky", 2);
        check(click(sticky, P.below(), Direction.UP) == InteractionResult.PASS && sticky.getCount() == 2,
                "adhesive may only be thrown");
        allowed = false;
        check(click(sticks, P.below(), Direction.UP) == InteractionResult.FAIL && sticks.getCount() == 3, "protected charge");
        allowed = true;
        for (var unsuitable : new net.minecraft.world.level.block.Block[]{Blocks.GLASS, Blocks.REDSTONE_BLOCK, Blocks.STONE_SLAB}) {
            world.setBlockAndUpdate(P.below(), unsuitable.defaultBlockState());
            check(click(sticks, P.below(), Direction.UP) == InteractionResult.FAIL && sticks.getCount() == 3,
                    "invalid support " + unsuitable);
        }
        world.setBlockAndUpdate(P.below(), Blocks.STONE.defaultBlockState());
        check(click(sticks, P.below(), Direction.UP).consumesAction()
                && click(sticks, other.south(), Direction.NORTH).consumesAction() && sticks.getCount() == 1, "placement cost");
        var floor = world.getBlockState(P).getShape(world, P).bounds();
        var wall = world.getBlockState(other).getShape(world, other).bounds();
        check(Math.abs(floor.getXsize() - .2) < 1e-6 && Math.abs(floor.maxY - .6) < 1e-6
                && Math.abs(wall.minZ - .7) < 1e-6 && wall.maxZ == 1, "selection shapes");
        var remote = item("remote", 1);
        click(remote, P, Direction.UP);
        long first = token(P);
        check(first != 0, "linked");
        var stale = remote.copy();
        click(item("remote", 1), P, Direction.UP);
        check(warned && token(P) == first, "foreign unlink");
        click(remote, P, Direction.UP);
        check(token(P) == 0 && !tag(remote).contains("ic2DynamiteLinks"), "unlink");
        click(remote, P, Direction.UP);
        click(remote, other, Direction.NORTH);
        check(token(P) != first && token(other) != 0, "fresh links");
        var crossDimension = remote.copy();
        CustomData.update(DataComponents.CUSTOM_DATA, crossDimension, tag -> {
            var saved = tag.getCompoundOrEmpty("ic2DynamiteLinks");
            saved.putLongArray("minecraft:the_nether", saved.getLongArray("minecraft:overworld").orElseThrow());
            saved.remove("minecraft:overworld");
            tag.put("ic2DynamiteLinks", saved);
        });
        use(crossDimension);
        check(token(P) != 0 && tag(crossDimension).getCompoundOrEmpty("ic2DynamiteLinks")
                .getLongArray("minecraft:the_nether").orElseThrow().length == 4, "cross-dimensional firing");
        use(stale);
        check(!tag(stale).contains("ic2DynamiteLinks") && token(P) != 0, "stale copy triggered a new charge");
        click(remote, P.below(), Direction.UP);
        allowed = false;
        use(remote);
        check(token(P) != 0 && token(other) != 0, "denied detonation");
        allowed = true;
        use(remote);
        use(remote);
        check(world.isEmptyBlock(P) && world.isEmptyBlock(other) && !tag(remote).contains("ic2DynamiteLinks"),
                "remote activation");
        var shots = world.getEntitiesOfClass(Projectile.class, ZONE);
        check(shots.size() == 2, "remote must prime each stick once");
        for (var shot : shots) {
            check(save(shot).getIntOr("ic2Fuse", -1) == 40, "placed fuse");
            shot.discard();
        }
    }

    private void throwAndReload() {
        world.setBlockAndUpdate(P, Blocks.STONE.defaultBlockState());
        for (var name : new String[]{"dynamite", "dynamite_sticky"}) {
            var stack = item(name, 2);
            check(use(stack).consumesAction() && stack.getCount() == 1, name + " throw");
            var shot = only(Projectile.class);
            check(Math.abs(shot.getX() - (getX() - .16)) < 1e-6 && Math.abs(shot.getY() - (getEyeY() - .1)) < 1e-6
                    && Math.abs(shot.getDeltaMovement().length() - 1) < .1, name + " origin/velocity");
            check(((ItemSupplier)shot).getItem().is(item("dynamite", 1).getItem()), "legacy thrown sprite");
            shot.setPos(8.5, P.getY()+.5, 6.5);
            shot.shoot(0, 0, 1, 2, 0);
            shot.tick();
            var data = save(shot);
            check(data.getLongOr("ic2Anchor", -1) == P.asLong() && data.getIntOr("ic2Fuse", -1) == 99
                    && Math.abs(shot.getZ() - 7.95) < 1e-6, name + " impact");
            shot.discard();
            var reloaded = shot.getType().create(world, EntitySpawnReason.LOAD);
            reloaded.load(TagValueInput.create(ProblemReporter.DISCARDING, world.registryAccess(), data));
            reloaded.tick();
            boolean sticky = name.endsWith("sticky");
            check(save(reloaded).getIntOr("ic2Fuse", -1) == (sticky ? 95 : 98), name + " reload fuse");
            if (sticky) {
                check(reloaded.position().equals(shot.position()) && reloaded.getDeltaMovement().equals(Vec3.ZERO),
                        "adhesive did not stay put");
                world.removeBlock(P, false);
                reloaded.tick();
                check(!save(reloaded).contains("ic2Anchor") && reloaded.getDeltaMovement().y < 0, "removed support");
            }
            reloaded.discard();
        }
    }

    private Entity create(String type) {
        var key = Identifier.fromNamespaceAndPath("ic2", type);
        return BuiltInRegistries.ENTITY_TYPE.getOptional(key).orElseThrow().create(world, EntitySpawnReason.COMMAND);
    }
    private void materialFixtures() {
        // The original registry used Material.WATER even for biogas and pahoehoe lava.
        var liquids = java.util.List.of("uu_matter", "construction_foam", "coolant", "creosote", "hot_coolant",
                "pahoehoe_lava", "biomass", "biogas", "distilled_water", "hot_water", "weed_ex", "heavy_water", "milk");
        var gases = java.util.List.of("steam", "superheated_steam", "air", "hydrogen", "oxygen");
        for (var group : java.util.List.of(liquids, gases)) for (var name : group) {
            var block = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("ic2", name)).orElseThrow();
            world.setBlockAndUpdate(P, block.defaultBlockState());
            check(!world.getFluidState(P).isEmpty(), "fluid fixture " + name);
            for (var hull : new String[]{"rubber_boat", "carbon_boat", "electric_boat"}) {
                var boat = (AbstractBoat)create(hull);
                boat.setPos(Vec3.atBottomCenterOf(P).add(0, .05, 0));
                boat.tick();
                check(boat.isUnderWater() == liquids.contains(name), "surface " + name + " / " + hull);
                boat.discard();
            }
            var shot = create("dynamite");
            shot.setPos(Vec3.atBottomCenterOf(P).add(0, .2, 0));
            shot.tick();
            check(save(shot).getIntOr("ic2Fuse", 0) == (liquids.contains(name) ? 2099 : 99), "wet fuse " + name);
            shot.discard();
            world.setBlockAndUpdate(P, Blocks.AIR.defaultBlockState());
        }
    }

    private void pointBlast() {
        var owner = pig(-.8);
        var close = pig(1.8);
        var outside = pig(3);
        var protectedPig = pig(.75);
        var stone = P.north();
        world.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
        for (String phase : new String[]{"IC2", "platform", "detonate"}) {
            boolean cancel = !phase.equals("detonate");
            use(item("dynamite", 2));
            var shot = only(Projectile.class);
            shot.setOwner(owner);
            shot.setPos(Vec3.atCenterOf(P));
            var data = save(shot);
            data.putInt("ic2Fuse", 0);
            shot.load(TagValueInput.create(ProblemReporter.DISCARDING, world.registryAccess(), data));
            int[] count = {0, 0, 0};
            Consumer<ExplosionEvent> listener = event -> {
                if (event.entity != shot) return;
                check(event.getWorld() == world && event.igniter == owner && event.pos.equals(Vec3.atCenterOf(P))
                        && event.power == 1 && event.rangeLimit == 1 && event.radiationRange == 0, "point event fields");
                count[0]++;
                if (phase.equals("IC2")) event.setCanceled(true);
            };
            Pre before = (level, event) -> {
                if (event.getDirectSourceEntity() != shot) return EventResult.pass();
                ++count[1];
                return phase.equals("platform") ? EventResult.interruptFalse() : EventResult.pass();
            };
            Detonate filter = (level, event, targets) -> {
                if (event.getDirectSourceEntity() != shot) return;
                ++count[2];
                check(!targets.contains(owner) && !targets.contains(outside) && targets.remove(protectedPig),
                        "wrong target list");
            };
            ExplosionEvent.START.register(listener);
            dev.architectury.event.events.common.ExplosionEvent.PRE.register(before);
            dev.architectury.event.events.common.ExplosionEvent.DETONATE.register(filter);
            try { shot.tick(); }
            finally {
                dev.architectury.event.events.common.ExplosionEvent.DETONATE.unregister(filter);
                dev.architectury.event.events.common.ExplosionEvent.PRE.unregister(before);
                ExplosionEvent.START.unregister(listener);
            }
            check(count[0] == 1 && count[1] == (phase.equals("IC2") ? 0 : 1) && count[2] == (cancel ? 0 : 1)
                    && shot.isRemoved(), "point event delivery " + phase + " " + java.util.Arrays.toString(count));
            check(protectedPig.getHealth() == 40, "vetoed target");
            check(world.getBlockState(stone).is(Blocks.STONE) == cancel, "point block cancellation");
            check(owner.getHealth() == 40 && close.getHealth() == (cancel ? 40 : 20) && outside.getHealth() == 40,
                    "point damage / owner immunity " + owner.getHealth() + " " + close.getHealth() + " " + outside.getHealth());
        }
    }

    static void verify(ServerLevel level) {
        var probe = new VehiclesProbe(level);
        var blocks = BlockPos.betweenClosed(P.offset(-4, -3, -4), P.offset(4, 3, 4));
        for (var pos : blocks) check(level.isEmptyBlock(pos), "site occupied at " + pos);
        check(level.getEntities((Entity)null, ZONE).isEmpty(), "site entities");
        try {
            probe.hulls();
            probe.remote();
            probe.throwAndReload();
            probe.materialFixtures();
            probe.pointBlast();
        } finally {
            for (var entity : level.getEntities((Entity)null, ZONE)) entity.discard();
            for (var pos : blocks) if (!level.isEmptyBlock(pos)) level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        }
        System.out.println("IC2_VEHICLES_PASS hulls, passengers, EU, permissions, links, throws, saves, 18 fluids and point events");
    }
}
