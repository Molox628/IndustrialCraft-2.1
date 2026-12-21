package ic2test.cells;

import com.mojang.authlib.GameProfile;
import dev.architectury.event.events.common.InteractionEvent;
import ic2.api.transport.FluidPort;
import ic2.api.energy.EnergyNode;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static net.minecraft.world.InteractionHand.*;

/** Drive the real block interactions, item consumption and fluid endpoint through public game APIs. */
final class CropProbe extends Player {
    private static final BlockPos PLOT = new BlockPos(13, 211, 11);
    private static final BlockPos TANK = PLOT.west();
    private static final Component LABEL = Component.literal("Field supply");
    private final ServerLevel world;
    private int permissions = Integer.MAX_VALUE;

    private CropProbe(ServerLevel world) {
        super(world, new GameProfile(UUID.randomUUID(), "CropTester"));
        this.world = world;
        setPos(13.5, 210, 8.5);
    }
    @Override public GameType gameMode() { return GameType.SURVIVAL; }
    @Override public boolean mayUseItemAt(BlockPos pos, Direction side, ItemStack stack) {
        return permissions-- > 0 && super.mayUseItemAt(pos, side, stack);
    }

    static void verify(ServerLevel world) {
        for (var pos : List.of(PLOT, PLOT.below(), TANK))
            check(world.isEmptyBlock(pos), "site occupied " + pos);
        var user = new CropProbe(world);
        try {
            world.setBlockAndUpdate(PLOT.below(), Blocks.FARMLAND.defaultBlockState());
            world.setBlockAndUpdate(PLOT, BuiltInRegistries.BLOCK.getOptional(id("crop_stick")).orElseThrow().defaultBlockState());
            world.setBlockAndUpdate(TANK, BuiltInRegistries.BLOCK.getOptional(id("iron_tank")).orElseThrow().defaultBlockState());
            user.weed();
            user.seedCycle();
            new CropProbe(world).guardedTransfers();
            user.pour("water", "minecraft:water", "water", 200);
            new CropProbe(world).pour("weed_ex", "ic2:weed_ex", "herbicide", 100);
            user.noRoom();
            user.cure();
            new CropProbe(world).matronMenu();
        } finally {
            for (var pos : List.of(PLOT, PLOT.below(), TANK))
                world.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            for (var drop : world.getEntitiesOfClass(ItemEntity.class, new AABB(PLOT).inflate(.5))) drop.discard();
        }
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError("Crop probe: " + message);
    }
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("ic2", name); }
    private static Item item(String name) { return BuiltInRegistries.ITEM.getOptional(id(name)).orElseThrow(); }
    private CompoundTag data() { return world.getBlockEntity(PLOT).saveCustomOnly(world.registryAccess()); }
    private void load(CompoundTag tag) {
        world.getBlockEntity(PLOT).loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING, world.registryAccess(), tag));
    }
    private void click() {
        var hit = new BlockHitResult(Vec3.atCenterOf(PLOT), Direction.NORTH, PLOT, false);
        var stack = getItemInHand(OFF_HAND);
        var result = world.getBlockState(PLOT).useItemOn(stack, world, this, OFF_HAND, hit);
        check(result.consumesAction(), "crop did not handle " + stack);
    }
    private void weed() {
        setItemInHand(OFF_HAND, new ItemStack(item("crop_stick")));
        click();
        var tag = data();
        check(tag.getBooleanOr("crossing", false) && getItemInHand(OFF_HAND).isEmpty(), "double sticks");
        tag.putString("crop", "weed");
        tag.putInt("size", 3);
        tag.putInt("water", 50);
        load(tag);
        setItemInHand(OFF_HAND, new ItemStack(item("weeding_trowel")));
        click();
        tag = data();
        check(tag.getBooleanOr("crossing", false) && !tag.contains("crop") && tag.getIntOr("water", 0) == 50,
                "trowel cleared underlying plot");
        var drops = world.getEntitiesOfClass(ItemEntity.class, new AABB(PLOT));
        check(drops.size() == 1 && drops.getFirst().getItem().is(item("weed"))
                && drops.getFirst().getItem().getCount() == 3, "wrong trowel yield");
        drops.forEach(ItemEntity::discard);
        world.getBlockState(PLOT).attack(world, PLOT, this);
        check(!data().getBooleanOr("crossing", true), "cannot retrieve the second stick");
    }

    private static ItemStack labelled(String name) {
        var stack = new ItemStack(item(name));
        stack.set(DataComponents.CUSTOM_NAME, LABEL);
        return stack;
    }
    private static CompoundTag custom(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }
    private ItemStack analyze(ItemStack seed) {
        var viewer = new HandheldProbe.Viewer(world);
        var scanner = new ItemStack(item("cropnalyzer"));
        CustomData.update(DataComponents.CUSTOM_DATA, scanner, tag -> tag.putInt("ic2Charge", 10000));
        viewer.use(MAIN_HAND, scanner);
        var menu = viewer.containerMenu;
        int eu = 10000;
        int[] costs = {10, 90, 900, 9000};
        for (int step = 0; step < costs.length; step++) {
            check(menu.getSlot(0).mayPlace(seed), "rejected seed at step " + step);
            menu.getSlot(0).set(seed);
            viewer.tickCount++;
            menu.broadcastChanges();
            seed = menu.getSlot(1).remove(1);
            check(!menu.getSlot(0).hasItem() && !menu.getSlot(1).hasItem(), "retained a second seed");
            check(custom(seed).getIntOr("scan", 0) == step + 1, "scan stage " + step);
            eu -= costs[step];
            check(custom(scanner).getIntOr("ic2Charge", 0) == eu, "scan cost at stage " + step);
            var lines = seed.getTooltipLines(Item.TooltipContext.of(world), this, TooltipFlag.NORMAL).stream()
                    .map(Component::getString).toList();
            check(lines.contains("Gr 17") == (step == 3) && lines.contains("Ga 8") == (step == 3)
                    && lines.contains("Re 31") == (step == 3), "unexpected scan tooltip " + lines);
        }
        menu.removed(viewer);
        return seed;
    }

    private void seedCycle() {
        check(world.getBlockState(PLOT).getCloneItemStack(world, PLOT, false).is(item("crop_stick")), "empty pick");
        var seed = new ItemStack(item("crop_seed_bag"));
        CustomData.update(DataComponents.CUSTOM_DATA, seed, tag -> {
            // The original seed item uses bytes, including a zero scan level.
            tag.putString("owner", "ic2");
            tag.putString("id", "reed");
            tag.putByte("growth", (byte)17);
            tag.putByte("gain", (byte)8);
            tag.putByte("resistance", (byte)31);
            tag.putByte("scan", (byte)0);
        });
        var scanned = analyze(seed);
        setItemInHand(OFF_HAND, scanned.copy());
        click();
        check(getItemInHand(OFF_HAND).isEmpty() && "reed".equals(data().getStringOr("crop", "")), "seed placement");
        var mature = data();
        mature.putInt("size", 3);
        load(mature);
        var copy = world.getBlockState(PLOT).getCloneItemStack(world, PLOT, false);
        check(ItemStack.matches(scanned, copy), "pick lost genome " + custom(copy));
        setItemInHand(OFF_HAND, new ItemStack(item("fertilizer"), 3));
        click();
        click();
        check(data().getIntOr("fertilizer", -1) == 100 && getItemInHand(OFF_HAND).getCount() == 1,
                "manual fertilizer at capacity");
        world.getBlockState(PLOT).attack(world, PLOT, this);
        var drops = world.getEntitiesOfClass(ItemEntity.class, new AABB(PLOT),
                entity -> entity.getItem().is(item("crop_seed_bag")));
        // Re 31 guarantees the first seed, the second is random.
        check(!data().contains("crop") && !drops.isEmpty() && drops.size() <= 2, "seed recovery");
        for (var entity : drops) {
            check(ItemStack.matches(scanned, entity.getItem()), "lost genome on recovery");
            entity.discard();
        }
        setItemInHand(OFF_HAND, scanned);
        click();
        check(data().getIntOr("scan", 0) == 4 && data().getIntOr("resistance", 0) == 31, "replant after harvest");
    }
    private int amount(String type) {
        var cell = getItemInHand(OFF_HAND);
        check(cell.is(item("partial_" + type + "_cell")) && LABEL.equals(cell.getHoverName()), "lost cell metadata");
        int amount = cell.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getIntOr("ic2CropMb", 0);
        check(cell.getTooltipLines(Item.TooltipContext.of(world), this, TooltipFlag.NORMAL).stream()
                .anyMatch(line -> line.getString().contains(amount + " mB")), "missing exact amount");
        return amount;
    }

    private boolean useTank() {
        return InteractionEvent.RIGHT_CLICK_BLOCK.invoker().click(this, OFF_HAND, TANK, Direction.NORTH).isTrue();
    }

    private void guardedTransfers() {
        var mature = data();
        mature.putInt("size", 3);
        mature.putInt("water", 0);
        load(mature);
        for (var container : List.of(labelled("lava_cell"), labelled("fluid_cell"), new ItemStack(Items.LAVA_BUCKET))) {
            setItemInHand(OFF_HAND, container.copy());
            click();
            check(ItemStack.matches(container, getItemInHand(OFF_HAND)) && data().getIntOr("size", 0) == 3
                    && data().getIntOr("water", -1) == 0, "wrong container harvested or watered plant");
        }
        setItemInHand(OFF_HAND, labelled("water_cell"));
        click();
        var tank = (FluidPort) world.getBlockEntity(TANK);
        String water = "minecraft:water";
        check(amount("water") == 800 && tank.fill(water, 31999, false) == 31999, "prepare 1 mB of space");
        permissions = 1;
        check(!useTank() && permissions == -1 && amount("water") == 800 && tank.drain(water, 32000, true) == 31999,
                "permissions revoked before commit");
        permissions = Integer.MAX_VALUE;
        setShiftKeyDown(true);
        check(useTank() && amount("water") == 799 && tank.drain(water, 32001, true) == 32000, "overfilled tank");
        setShiftKeyDown(false);
        check(!useTank() && amount("water") == 799 && tank.drain(water, 32001, false) == 32000,
                "replayed click reversed partial transfer");
    }

    private void pour(String type, String fluid, String key, int capacity) {
        var original = labelled(type + "_cell");
        setItemInHand(OFF_HAND, original.copy());
        var tag = data();
        tag.putInt(key, capacity - 1);
        load(tag);
        click();
        check(data().getIntOr(key, -1) == capacity && amount(type) == 999, "1 mB top-off " + type);
        click();
        check(amount(type) == 999, "repeat against full plot " + type);

        var tank = (FluidPort) world.getBlockEntity(TANK);
        check(tank.fill(fluid, 1, false) == 1, "cannot prepare tank");
        check(useTank(), "cannot refill " + type);
        check(ItemStack.matches(original, getItemInHand(OFF_HAND)) && tank.drain(fluid, 1, true) == 0, "refill volume");
        check(!useTank()
                && ItemStack.matches(original, getItemInHand(OFF_HAND)), "reverse transfer on repeat packet");

        int remaining = 1000;
        while (remaining > 0) {
            tag = data();
            tag.putInt(key, 0);
            load(tag);
            click();
            remaining -= capacity;
            check(data().getIntOr(key, -1) == capacity, "underfilled plot");
            if (remaining > 0) check(amount(type) == remaining, "lost fluid " + type);
        }
        check(ItemStack.matches(labelled("fluid_cell"), getItemInHand(OFF_HAND)), "missing empty cell");
    }

    private void noRoom() {
        var tag = data();
        tag.putInt("water", 0);
        load(tag);
        setItemInHand(OFF_HAND, new ItemStack(Items.WATER_BUCKET));
        click();
        check(getItemInHand(OFF_HAND).is(Items.WATER_BUCKET) && data().getIntOr("water", -1) == 0,
                "bucket allowed partial drain");
        var original = labelled("water_cell").copyWithCount(2);
        for (int slot = 0; slot < 36; slot++) getInventory().setItem(slot, new ItemStack(Items.STONE, 64));
        setItemInHand(OFF_HAND, original.copy());
        click();
        check(ItemStack.matches(original, getItemInHand(OFF_HAND)) && data().getIntOr("water", -1) == 0,
                "no room for remainder");
        getInventory().setItem(12, ItemStack.EMPTY);
        click();
        check(ItemStack.matches(labelled("water_cell"), getItemInHand(OFF_HAND))
                && getInventory().getItem(12).is(item("partial_water_cell")) && data().getIntOr("water", -1) == 200,
                "stack split");
    }

    private void cure() {
        var radiation = BuiltInRegistries.MOB_EFFECT.get(id("radiation")).orElseThrow();
        var affects = List.of(MobEffects.NAUSEA, MobEffects.MINING_FATIGUE, MobEffects.HUNGER, MobEffects.SLOWNESS,
                MobEffects.WEAKNESS, MobEffects.BLINDNESS, MobEffects.POISON, MobEffects.WITHER);
        for (int ticks : new int[]{599, 600, 601}) {
            addEffect(new MobEffectInstance(radiation, ticks, 3));
            for (var effect : affects) addEffect(new MobEffectInstance(effect, 500));
            addEffect(new MobEffectInstance(MobEffects.SPEED, 500));
            var food = new ItemStack(item("terra_wart"), 2);
            setItemInHand(MAIN_HAND, food);
            check(!canEat(false) && food.use(world, this, MAIN_HAND).consumesAction(), "edible at full hunger");
            check(food.finishUsingItem(world, this).getCount() == 1, "consumed count");
            stopUsingItem();
            check(affects.stream().noneMatch(this::hasEffect) && hasEffect(MobEffects.SPEED), "curative scope");
            var left = getEffect(radiation);
            check(ticks <= 600 ? left == null : left != null && left.getDuration() == ticks - 600
                    && left.getAmplifier() == 3, "radiation " + ticks);
        }
    }

    private void matronMenu() {
        world.setBlockAndUpdate(TANK, BuiltInRegistries.BLOCK.getOptional(id("cropmatron")).orElseThrow().defaultBlockState());
        var tile = (BaseContainerBlockEntity) world.getBlockEntity(TANK);
        var menu = tile.createMenu(1, getInventory(), this);
        check(menu != null && menu.slots.size() == 52, "matron slot layout");
        containerMenu = menu;
        try {
            var water = labelled("partial_water_cell");
            CustomData.update(DataComponents.CUSTOM_DATA, water, tag -> tag.putInt("ic2CropMb", 61));
            menu.getSlot(0).set(water.copy());
            check(ItemStack.matches(water, menu.quickMoveStack(this, 0)) && !menu.getSlot(0).hasItem()
                    && ItemStack.matches(water, tile.getItem(7)) && tile.getItem(8).isEmpty(), "shift-clicked partial cell");
            menu.getSlot(0).set(water.copy());
            check(menu.quickMoveStack(this, 0).isEmpty() && ItemStack.matches(water, menu.getSlot(0).getItem())
                    && ItemStack.matches(water, tile.getItem(7)) && tile.getItem(8).isEmpty(), "spill into pesticide input");

            int[] readings = new int[3];
            menu.addSlotListener(new ContainerListener() {
                @Override public void slotChanged(AbstractContainerMenu source, int slot, ItemStack value) {}
                @Override public void dataChanged(AbstractContainerMenu source, int index, int value) {
                    readings[index] = value;
                }
            });
            ((EnergyNode) tile).insertEu(9876);
            ((FluidPort) tile).fill("minecraft:water", 456, false);
            ((FluidPort) tile).fill("ic2:weed_ex", 1701, false);
            menu.broadcastChanges();
            check(readings[0] == 9876 && readings[1] == 456 && readings[2] == 1701, "energy, water and Weed-EX sync");
        } finally {
            tile.clearContent();
            menu.removed(this);
            containerMenu = inventoryMenu;
        }
    }
}
