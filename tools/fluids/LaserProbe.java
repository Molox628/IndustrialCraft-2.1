package ic2test.cells;

import com.mojang.authlib.GameProfile;
import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.BlockEvent;
import ic2.api.event.ExplosionEvent;
import ic2.api.event.LaserEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static net.minecraft.world.InteractionHand.MAIN_HAND;

/** Fire the installed tool at real blocks. The fixture runs with world ticks frozen. */
final class LaserProbe extends ServerPlayer {
    private static final Identifier LASER = Identifier.parse("ic2:mining_laser");
    private static final BlockPos AT = new BlockPos(8, 232, 8);
    private static final AABB AREA = new AABB(3, 227, 2, 14, 241, 14);
    private final List<Entity> shots = new ArrayList<>();
    private final Set<BlockPos> targets = new HashSet<>();
    private String warning;
    private BlockPos blocked;

    private LaserProbe(ServerLevel level) {
        super(level.getServer(), level, new GameProfile(UUID.randomUUID(), "LaserTester"), ClientInformation.createDefault());
        setPos(8.5, 231, 5.5);
    }
    @Override public GameType gameMode() { return GameType.SURVIVAL; }
    @Override public void awardStat(Stat<?> stat, int count) {}
    @Override public void sendOverlayMessage(Component message) { warning = message.getString(); }
    @Override public boolean mayInteract(ServerLevel level, BlockPos pos) {
        return !pos.equals(blocked) && super.mayInteract(level, pos);
    }

    static void verify(ServerLevel level) {
        var player = new LaserProbe(level);
        Consumer<LaserEvent.LaserShootEvent> listener = event -> {
            if (event.owner == player) player.shots.add(event.lasershot);
        };
        LaserEvent.SHOOT.register(listener);
        try {
            player.energyAndRange();
            player.patterns();
            player.impacts();
            player.vetoes();
            player.checkPermissions();
            player.livingTarget();
            player.explosives();
        } finally {
            LaserEvent.SHOOT.unregister(listener);
            player.clean();
        }
    }

    private static void check(boolean success, String label) {
        if (!success) throw new AssertionError("Mining laser: " + label);
    }
    private void clean() {
        for (var beam : shots) if (!beam.isRemoved()) beam.discard();
        shots.clear();
        for (var pos : targets) level().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        targets.clear();
        for (var entity : level().getEntitiesOfClass(ItemEntity.class, AREA)) entity.discard();
        for (var entity : level().getEntitiesOfClass(PrimedTnt.class, AREA)) entity.discard();
    }
    private void place(BlockPos pos, Block block) {
        check(level().isEmptyBlock(pos), "test position occupied " + pos);
        targets.add(pos);
        level().setBlockAndUpdate(pos, block.defaultBlockState());
    }
    private void fire(int mode, int charge, int cost, int count, float pitch, BlockPos aim) {
        fire(mode, charge, cost, count, pitch, aim, false);
    }
    private void fire(int mode, int charge, int cost, int count, float pitch, BlockPos aim, boolean activate) {
        check(shots.isEmpty(), "previous shot still tracked");
        var gun = new ItemStack(BuiltInRegistries.ITEM.getOptional(LASER).orElseThrow());
        CustomData.update(DataComponents.CUSTOM_DATA, gun, tag -> {
            tag.putInt("ic2Charge", charge);
            tag.putInt("laserSetting", mode);
        });
        setItemInHand(MAIN_HAND, gun);
        setXRot(pitch);
        setYRot(0);
        if (aim == null) gun.use(level(), this, MAIN_HAND);
        else {
            var hit = new BlockHitResult(Vec3.atCenterOf(aim), Direction.NORTH, aim, false);
            if (activate) gameMode.useItemOn(this, level(), gun, MAIN_HAND, hit);
            else gun.useOn(new UseOnContext(this, MAIN_HAND, hit));
        }
        int remaining = gun.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getIntOr("ic2Charge", 0);
        check(remaining == charge - cost, "mode " + mode + " cost " + (charge - remaining));
        check(shots.size() == count, "mode " + mode + " attempted " + shots.size() + " beams");
        for (var beam : shots) {
            check(LASER.equals(BuiltInRegistries.ENTITY_TYPE.getKey(beam.getType())), "registry id");
            check(Math.abs(beam.getDeltaMovement().length() - 1) < 1e-6, "speed");
        }
    }
    private void tick(int count) {
        for (int t = 0; t < count; t++) for (var beam : shots) if (!beam.isRemoved()) {
            beam.tickCount++;
            beam.tick();
        }
    }
    private void energyAndRange() {
        fire(0, 1249, 0, 0, 0, null);
        for (String id : List.of("advanced_batpack", "energy_pack")) {
            var pack = new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse("ic2:" + id)).orElseThrow());
            CustomData.update(DataComponents.CUSTOM_DATA, pack, tag -> tag.putInt("ic2Charge", 1250));
            setItemSlot(EquipmentSlot.CHEST, pack);
            boolean compatible = id.equals("energy_pack");
            fire(0, 0, 0, compatible ? 1 : 0, 0, null);
            int charge = pack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getIntOr("ic2Charge", 0);
            check(charge == (compatible ? 0 : 1250), "wrong pack transfer " + id);
            setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            clean();
        }
        fire(3, 8000, 0, 0, 0, null);
        fire(7, 8000, 7500, 0, 0, null);
        fire(3, 8000, 0, 0, 70, AT);
        check(warning != null && !warning.isBlank(), "steep angle message");
        int[] costs = {1250, 100, 5000, 3000, 2500};
        int[] lengths = {10, 4, 40, 10, 16};
        for (int mode : List.of(0, 1, 2, 4)) {
            fire(mode, costs[mode], costs[mode], 1, -90, null);
            var beam = shots.getFirst();
            check(level().getEntity(beam.getId()) == beam, "beam not spawned");
            check(Math.abs(beam.getY() - getEyeY() - .2) < 1e-6, "muzzle offset");
            double y = beam.getY();
            tick(lengths[mode]);
            check(!beam.isRemoved() && Math.abs(beam.getY() - y - lengths[mode]) < 1e-5, "range " + mode);
            tick(1);
            check(beam.isRemoved(), "never expired " + mode);
            clean();
        }
    }
    private void patterns() {
        for (int angle : List.of(0, -90)) {
            fire(5, 10000, 10000, 25, angle, null);
            var directions = new HashSet<Vec3>();
            for (var beam : shots) directions.add(beam.getDeltaMovement());
            check(directions.size() == 25, "scatter duplicates at " + angle);
            clean();
        }
        fire(3, 3000, 3000, 1, 25, AT.above());
        var shot = shots.getFirst();
        check(shot.getDeltaMovement().y == 0 && shot.getY() == AT.getY() + 1.5, "horizontal height");
        clean();
        // ItemToolMiningLaser.onItemUseFirst takes priority over an interactive block.
        place(AT, Blocks.NOTE_BLOCK);
        var initial = level().getBlockState(AT);
        fire(3, 9000, 3000, 1, 0, AT, true);
        check(level().getBlockState(AT) == initial, "activated block instead of firing");
        tick(3);
        check(level().isEmptyBlock(AT), "interactive target");
        clean();
        for (boolean vertical : List.of(false, true)) {
            var centre = vertical ? AT.above(3).west() : AT;
            for (int x = -1; x <= 1; x++) for (int second = -1; second <= 1; second++)
                place(vertical ? centre.offset(x, 0, second) : centre.offset(x, second, 0), Blocks.STONE);
            fire(7, 3000, 3000, 9, vertical ? -70 : 10, centre);
            tick(2);
            check(targets.stream().noneMatch(level()::isEmptyBlock), "instantaneous 3x3");
            tick(1);
            check(targets.stream().allMatch(level()::isEmptyBlock), "3x3 alignment " + vertical);
            clean();
        }
    }

    private void impacts() {
        place(AT, Blocks.STONE);
        place(AT.south(), Blocks.STONE);
        fire(1, 100, 100, 1, 0, null);
        tick(2);
        check(!level().isEmptyBlock(AT), "instantaneous low focus");
        tick(2);
        check(level().isEmptyBlock(AT) && level().getBlockState(AT.south()).is(Blocks.STONE), "low focus limit");
        clean();
        place(AT.north(), Blocks.GLASS);
        place(AT, Blocks.GLASS_PANE);
        place(AT.south(), BuiltInRegistries.BLOCK.getOptional(Identifier.parse("ic2:reinforced_glass")).orElseThrow());
        place(AT.south(2), Blocks.STONE);
        fire(0, 1250, 1250, 1, 0, null);
        List<Float> powers = new ArrayList<>();
        Consumer<LaserEvent.LaserHitsBlockEvent> glass = e -> powers.add(e.power);
        LaserEvent.HIT_BLOCK.register(glass);
        try { tick(6); } finally { LaserEvent.HIT_BLOCK.unregister(glass); }
        check(powers.equals(List.of(4.5f, 4f, 3.5f, 3f, 2.5f)), "transparent attenuation " + powers);
        check(level().getBlockState(AT.north()).is(Blocks.GLASS) && level().getBlockState(AT).is(Blocks.GLASS_PANE)
                && !level().isEmptyBlock(AT.south()) && level().isEmptyBlock(AT.south(2)), "transparent glass");
        clean();
        for (var barrier : List.of(Blocks.WATER, Blocks.BEDROCK, Blocks.OBSIDIAN)) {
            place(AT, barrier);
            place(AT.south(), Blocks.STONE);
            fire(0, 1250, 1250, 1, 0, null);
            tick(5);
            check(shots.getFirst().isRemoved() && level().getBlockState(AT).is(barrier)
                    && !level().isEmptyBlock(AT.south()), "barrier " + barrier);
            clean();
        }
        // BlocksItems classified even biogas as Material.WATER. Steam used another material.
        for (String liquid : List.of("distilled_water", "biogas", "steam")) {
            var fluid = BuiltInRegistries.BLOCK.getOptional(Identifier.parse("ic2:" + liquid)).orElseThrow();
            place(AT, fluid);
            place(AT.south(), Blocks.STONE);
            fire(0, 1250, 1250, 1, 0, null);
            tick(5);
            boolean passes = liquid.equals("steam");
            check(level().getBlockState(AT).is(fluid) && level().isEmptyBlock(AT.south()) == passes
                    && shots.getFirst().isRemoved() != passes, "IC2 liquid " + liquid);
            clean();
        }
        place(AT, Blocks.STAINED_GLASS.white());
        place(AT.south(), Blocks.STONE);
        fire(1, 100, 100, 1, 0, null);
        tick(4);
        check(level().isEmptyBlock(AT) && !level().isEmptyBlock(AT.south()), "stained glass was transparent");
        clean();
        place(AT, Blocks.SAND);
        place(AT.south(), Blocks.STONE);
        fire(4, 2500, 2500, 1, 0, null);
        tick(5);
        check(level().getBlockState(AT).is(Blocks.GLASS) && !level().isEmptyBlock(AT.south()), "smelted glass");
        clean();
        place(AT, Blocks.IRON_ORE);
        fire(4, 2500, 2500, 1, 0, null);
        tick(4);
        var drops = level().getEntitiesOfClass(ItemEntity.class, AREA);
        check(drops.size() == 1 && drops.getFirst().getItem().is(Items.IRON_INGOT), "smelted item drop");
        clean();
        place(AT, Blocks.OAK_LOG);
        fire(4, 2500, 2500, 1, 0, null);
        tick(4);
        check(level().isEmptyBlock(AT) && level().getEntitiesOfClass(ItemEntity.class, AREA).isEmpty(), "burned wood");
        clean();
    }

    private void vetoes() {
        Consumer<LaserEvent.LaserShootEvent> cancel = event -> event.setCanceled(true);
        LaserEvent.SHOOT.register(cancel);
        try {
            fire(7, 3000, 3000, 1, 0, AT);
            check(level().getEntity(shots.getFirst().getId()) == null, "canceled centre launched surrounding beams");
        } finally { LaserEvent.SHOOT.unregister(cancel); clean(); }

        place(AT, Blocks.STONE);
        BlockEvent.Break veto = (world, pos, state, player) ->
                AT.equals(pos) ? EventResult.interruptFalse() : EventResult.pass();
        BlockEvent.BREAK.register(veto);
        try {
            fire(0, 1250, 1250, 1, 0, null);
            tick(4);
            check(shots.getFirst().isRemoved() && !level().isEmptyBlock(AT), "native break veto");
        } finally { BlockEvent.BREAK.unregister(veto); clean(); }

        place(AT, Blocks.STONE);
        Consumer<LaserEvent.LaserHitsBlockEvent> replace = e ->
                level().setBlockAndUpdate(e.pos, Blocks.IRON_BLOCK.defaultBlockState());
        LaserEvent.HIT_BLOCK.register(replace);
        try {
            fire(0, 1250, 1250, 1, 0, null);
            tick(3);
            check(shots.getFirst().isRemoved() && level().getBlockState(AT).is(Blocks.IRON_BLOCK)
                    && level().getEntitiesOfClass(ItemEntity.class, AREA).isEmpty(), "mined a replacement block");
        } finally { LaserEvent.HIT_BLOCK.unregister(replace); clean(); }

        place(AT, Blocks.STONE);
        place(AT.west(), Blocks.SAND);
        Consumer<LaserEvent.LaserHitsBlockEvent> redirect = e -> {
            e.pos = e.pos.west();
            e.smelt = true;
        };
        LaserEvent.HIT_BLOCK.register(redirect);
        try {
            fire(0, 1250, 1250, 1, 0, null);
            tick(4);
            check(level().getBlockState(AT).is(Blocks.STONE) && level().getBlockState(AT.west()).is(Blocks.GLASS),
                    "explicit hit redirection");
        } finally { LaserEvent.HIT_BLOCK.unregister(redirect); clean(); }

        place(AT, Blocks.STONE);
        place(AT.south(), Blocks.STONE);
        Consumer<LaserEvent.LaserHitsBlockEvent> intercept = event -> {
            if (event.pos.equals(AT)) event.removeBlock = false;
            else event.dropChance = 0;
        };
        LaserEvent.HIT_BLOCK.register(intercept);
        try {
            fire(0, 1250, 1250, 1, 0, null);
            tick(5);
            check(!level().isEmptyBlock(AT) && level().isEmptyBlock(AT.south())
                    && level().getEntitiesOfClass(ItemEntity.class, AREA).isEmpty(), "drop and removal flags");
        } finally { LaserEvent.HIT_BLOCK.unregister(intercept); clean(); }
    }

    private void checkPermissions() {
        place(AT, Blocks.STONE);
        try {
            GameType.ADVENTURE.updatePlayerAbilities(getAbilities());
            fire(0, 1250, 0, 0, 0, null);
            GameType.SURVIVAL.updatePlayerAbilities(getAbilities());
            fire(0, 1250, 1250, 1, 0, null);
            GameType.SPECTATOR.updatePlayerAbilities(getAbilities());
            tick(3);
            check(shots.getFirst().isRemoved() && !level().isEmptyBlock(AT), "rights lost in flight");
        } finally { GameType.SURVIVAL.updatePlayerAbilities(getAbilities()); clean(); }

        place(AT, Blocks.CHEST);
        var chest = (net.minecraft.world.Container)level().getBlockEntity(AT);
        chest.setItem(0, new ItemStack(Items.DIAMOND, 4));
        try {
            blocked = AT;
            fire(0, 1250, 1250, 1, 0, null);
            tick(4);
            check(shots.getFirst().isRemoved() && level().getBlockEntity(AT) == chest && chest.getItem(0).getCount() == 4
                    && level().getEntitiesOfClass(ItemEntity.class, AREA).isEmpty(), "protected container");
            blocked = null;
            shots.clear();
            fire(0, 1250, 1250, 1, 0, null);
            tick(4);
            int diamonds = level().getEntitiesOfClass(ItemEntity.class, AREA).stream().map(ItemEntity::getItem)
                    .filter(item -> item.is(Items.DIAMOND)).mapToInt(ItemStack::getCount).sum();
            check(level().isEmptyBlock(AT) && diamonds == 4, "container contents duplicated or lost");
        } finally { blocked = null; clean(); }
    }

    private void livingTarget() {
        var pig = new Pig(EntityTypes.PIG, level());
        pig.setNoAi(true);
        pig.setPos(8.5, 232.3, 7.45);
        check(level().addFreshEntity(pig), "could not spawn pig");
        Consumer<LaserEvent.LaserHitsEntityEvent> skip = event -> {
            event.setCanceled(true);
            event.passThrough = true;
        };
        try {
            float before = pig.getHealth();
            var rules = level().getGameRules();
            boolean pvp = rules.get(GameRules.PVP);
            var victim = new LaserProbe(level());
            Consumer<LaserEvent.LaserHitsEntityEvent> redirect = event -> event.hitEntity = victim;
            LaserEvent.HIT_ENTITY.register(redirect);
            try {
                rules.set(GameRules.PVP, false, level().getServer());
                fire(4, 2500, 2500, 1, 0, null);
                tick(4);
                check(shots.getFirst().isRemoved() && !victim.isOnFire() && victim.getHealth() == victim.getMaxHealth(),
                        "disabled PvP did not protect from direct damage or fire");
            } finally {
                rules.set(GameRules.PVP, pvp, level().getServer());
                LaserEvent.HIT_ENTITY.unregister(redirect);
                clean();
            }
            place(AT, Blocks.STONE);
            LaserEvent.HIT_ENTITY.register(skip);
            try {
                fire(0, 1250, 1250, 1, 0, null);
                tick(4);
                check(pig.getHealth() == before && !pig.isOnFire() && level().isEmptyBlock(AT), "pass-through entity");
            } finally { LaserEvent.HIT_ENTITY.unregister(skip); clean(); }
            place(AT, Blocks.STONE);
            fire(4, 2500, 2500, 1, 0, null);
            tick(4);
            check(pig.getHealth() == before - 7 && pig.getRemainingFireTicks() == 280 && !level().isEmptyBlock(AT),
                    "nearest entity, damage and fire " + pig.getHealth() + " " + pig.getRemainingFireTicks());
        } finally { pig.discard(); clean(); }
    }

    private void explosives() {
        place(AT, Blocks.TNT);
        fire(0, 1250, 1250, 1, 0, null);
        tick(3);
        check(level().isEmptyBlock(AT) && level().getEntitiesOfClass(PrimedTnt.class, AREA).size() == 1, "TNT priming");
        clean();
        List<Vec3> blasts = new ArrayList<>();
        Consumer<ExplosionEvent> listener = event -> {
            if (event.igniter != this) return;
            check(event.power == 5 && shots.contains(event.entity), "wrong explosion source");
            blasts.add(event.pos);
            event.setCanceled(true);
        };
        ExplosionEvent.START.register(listener);
        try {
            Consumer<LaserEvent.LaserExplodesEvent> veto = e -> e.setCanceled(true);
            LaserEvent.EXPLODE.register(veto);
            try {
                place(AT, Blocks.STONE);
                fire(6, 5000, 5000, 1, 0, null);
                tick(3);
                check(blasts.isEmpty() && shots.getFirst().isRemoved() && !level().isEmptyBlock(AT), "laser veto");
            } finally { LaserEvent.EXPLODE.unregister(veto); clean(); }
            place(AT, Blocks.STONE);
            fire(6, 5000, 5000, 1, 0, null);
            tick(2);
            check(blasts.isEmpty(), "early detonation");
            tick(1);
            check(blasts.size() == 1 && shots.getFirst().isRemoved() && Math.abs(blasts.getFirst().z - 7.7) < 1e-6
                    && !level().isEmptyBlock(AT), "contact explosion or cancellation");
            clean();
            fire(6, 5000, 5000, 1, -90, null);
            tick(24);
            check(blasts.size() == 1, "early airburst");
            tick(1);
            check(blasts.size() == 2 && Math.abs(blasts.getLast().y - getEyeY() - 24.2) < 1e-6, "airburst");
        } finally { ExplosionEvent.START.unregister(listener); clean(); }
    }
}
