package ic2test.cells;

import ic2.port.transport.ItemNeighbors;
import ic2.port.transport.Upgrades;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** Gameplay checks against actual IC2 blocks, menus and loader transactions in the temporary test world. */
final class AdvancedProbe {
    private static final BlockPos OWNER = new BlockPos(9, 242, 10);
    static final BlockPos TARGET = OWNER.east();
    static final Block FOREIGN = Blocks.CHISELED_QUARTZ_BLOCK;
    private static Runnable afterStaging;

    static void staged() {
        var action = afterStaging;
        afterStaging = null;
        if (action != null) action.run();
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError("Advanced transfer: " + reason);
    }

    private static ItemStack upgrade(String id, int count) {
        var item = BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("ic2", id + "_upgrade")).orElseThrow();
        var result = new ItemStack(item, count);
        CustomData.update(DataComponents.CUSTOM_DATA, result, tag -> tag.putByte("dir", (byte)6));
        return result;
    }

    private static WorldlyContainer place(ServerLevel level, BlockPos pos) {
        return place(level, pos, "item_buffer_2");
    }

    private static WorldlyContainer place(ServerLevel level, BlockPos pos, String name) {
        var block = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("ic2", name)).orElseThrow();
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        return (WorldlyContainer)level.getBlockEntity(pos);
    }

    private static void clear(ServerLevel level, BlockPos... positions) {
        for (var pos : positions) {
            if (level.getBlockEntity(pos) instanceof Container inventory) inventory.clearContent();
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        }
    }

    private static ItemStack configured(ServerLevel level, boolean pulling) {
        var user = new HandheldProbe.Viewer(level);
        var hand = pulling ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        var module = upgrade("advanced_" + (pulling ? "pulling" : "ejector"), 2);
        CustomData.update(DataComponents.CUSTOM_DATA, module, tag -> {
            var range = new CompoundTag();
            range.putBoolean("active", true);
            range.putByte("type", (byte)3);
            range.putString("normal", "0");
            range.putString("extra", "5");
            range.putByte("extraComp", (byte)1);
            tag.put("metaSettings", range);
        });
        user.use(hand, module);
        var menu = user.containerMenu;
        check(menu.slots.size() == 45 && user.data[1] == 3, "layout or imported range");
        check(menu.clickMenuButton(user, 0) && user.data[1] == 0, "disable comparison");
        check(menu.clickMenuButton(user, 1) && menu.clickMenuButton(user, 1), "toggle energy");
        check(menu.clickMenuButton(user, 0) && user.data[1] == 3, "lost range on re-enable");
        var ghost = new ItemStack(Items.IRON_PICKAXE);
        ghost.setDamageValue(7);
        menu.setCarried(ghost);
        menu.clicked(0, 0, ContainerInput.PICKUP, user);
        ghost.setDamageValue(12);
        menu.clicked(0, 1, ContainerInput.PICKUP, user);
        check(menu.getSlot(0).getItem().getDamageValue() == 7 && menu.getCarried().getDamageValue() == 12,
                "matching hologram changed or shared the cursor stack");
        menu.setCarried(ItemStack.EMPTY);
        menu.clicked(0, 1, ContainerInput.PICKUP, user);
        check(!menu.getSlot(0).hasItem(), "right-click clear");
        menu.setCarried(new ItemStack(Items.DIAMOND, 17));
        menu.clicked(0, 0, ContainerInput.PICKUP, user);
        check(menu.getSlot(0).getItem().getCount() == 1 && menu.getCarried().getCount() == 17, "cursor consumed");
        menu.setCarried(ItemStack.EMPTY);
        int locked = pulling ? 40 : user.getInventory().getSelectedSlot();
        var snapshot = module.copy();
        for (var action : ContainerInput.values()) {
            if (action == ContainerInput.PICKUP || action == ContainerInput.QUICK_CRAFT) continue;
            menu.clicked(0, action == ContainerInput.SWAP ? locked : 0, action, user);
            if (!pulling) menu.clicked(36 + locked, 1, action, user);
        }
        menu.clicked(9, locked, ContainerInput.SWAP, user);
        if (!pulling) menu.clicked(36 + locked, 0, ContainerInput.PICKUP, user);
        check(menu.getCarried().isEmpty() && menu.getSlot(0).getItem().is(Items.DIAMOND)
                && user.getItemInHand(hand) == module && ItemStack.matches(module, snapshot), "protected hand or sample");
        var replacement = snapshot.copy();
        user.setItemInHand(hand, replacement);
        menu.clicked(0, 0, ContainerInput.PICKUP, user);
        check(!menu.stillValid(user) && !menu.clickMenuButton(user, 0) && ItemStack.matches(module, snapshot)
                && ItemStack.matches(replacement, snapshot), "edited a stale menu");
        return module;
    }

    private static void machineFaces(ServerLevel level) {
        try {
            var machine = place(level, OWNER, "macerator");
            var upgrade = upgrade("advanced_pulling", 1);
            machine.setItem(7, upgrade);
            machine.setItem(0, new ItemStack(Items.RAW_COPPER));
            machine.setItem(1, new ItemStack(Items.GRAVEL));
            for (Direction side : Direction.values()) {
                for (int index : machine.getSlotsForFace(side))
                    check(index == 0 || index == 1, "private slot exposed on " + side);
                check(machine.canPlaceItemThroughFace(0, machine.getItem(0), side)
                        && machine.canTakeItemThroughFace(1, machine.getItem(1), side)
                        && !machine.canTakeItemThroughFace(0, machine.getItem(0), side)
                        && !machine.canPlaceItemThroughFace(7, upgrade, side)
                        && !machine.canTakeItemThroughFace(7, upgrade, side), "process access " + side);
            }
            clear(level, OWNER);
            var furnace = place(level, OWNER, "iron_furnace");
            var log = new ItemStack(Items.OAK_LOG);
            check(furnace.canPlaceItemThroughFace(0, log, Direction.UP)
                    && !furnace.canPlaceItemThroughFace(2, log, Direction.UP)
                    && !furnace.canPlaceItemThroughFace(0, log, Direction.NORTH)
                    && furnace.canPlaceItemThroughFace(2, log, Direction.NORTH), "smelting vs. fuel priority");
            furnace.setItem(1, new ItemStack(Items.IRON_INGOT));
            furnace.setItem(2, new ItemStack(Items.BUCKET));
            check(furnace.canTakeItemThroughFace(1, furnace.getItem(1), Direction.DOWN)
                    && !furnace.canTakeItemThroughFace(2, furnace.getItem(2), Direction.DOWN)
                    && !furnace.canTakeItemThroughFace(1, furnace.getItem(1), Direction.NORTH)
                    && furnace.canTakeItemThroughFace(2, furnace.getItem(2), Direction.NORTH), "residue priority");
            furnace.setItem(1, ItemStack.EMPTY);
            check(furnace.canTakeItemThroughFace(2, furnace.getItem(2), Direction.DOWN), "residue fallback");
        } finally {
            clear(level, OWNER);
        }
    }

    private static void processPorts(ServerLevel level) {
        var battery = new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse("ic2:re_battery")).orElseThrow());
        CustomData.update(DataComponents.CUSTOM_DATA, battery, tag -> tag.putInt("ic2Charge", 550));
        var module = upgrade("advanced_pulling", 1);
        for (String machine : new String[]{"induction_furnace", "solid_canner", "fluid_bottler",
                "matter_generator", "replicator", "scanner_machine", "pattern_storage"}) {
            boolean disk = machine.equals("scanner_machine") || machine.equals("pattern_storage");
            int output = disk ? 2 : machine.equals("replicator") ? 4 : 1;
            int socket = machine.startsWith("induction") || machine.equals("solid_canner")
                    || machine.equals("fluid_bottler") ? 4 : 3;
            try {
                var owner = place(level, OWNER);
                owner.setItem(9, upgrade("pulling", 1));
                var machineInv = place(level, TARGET, machine);
                var product = disk ? new ItemStack(BuiltInRegistries.ITEM.getOptional(
                        Identifier.parse("ic2:crystal_memory")).orElseThrow()) : new ItemStack(Items.IRON_INGOT);
                CustomData.update(DataComponents.CUSTOM_DATA, product, tag -> tag.putString("ic2Test", machine));
                for (var front : Direction.Plane.HORIZONTAL) {
                    level.setBlockAndUpdate(TARGET, level.getBlockState(TARGET).setValue(HORIZONTAL_FACING, front));
                    for (var side : Direction.values()) {
                        for (int index : machineInv.getSlotsForFace(side))
                            check(index < 5 && index != socket, machine + " exposed discharge or upgrade");
                        check(!machineInv.canPlaceItemThroughFace(socket, battery, side)
                                && !machineInv.canTakeItemThroughFace(socket, battery, side)
                                && !machineInv.canPlaceItemThroughFace(5, module, side)
                                && !machineInv.canTakeItemThroughFace(5, module, side)
                                && machineInv.canTakeItemThroughFace(output, product, side), machine + " IO " + front + "/" + side);
                        if (disk) check(!machineInv.canTakeItemThroughFace(0, product, side), machine + " scanner input");
                    }
                    machineInv.setItem(output, product.copy());
                    Upgrades.operate(level, OWNER, owner, 9);
                    check(ItemStack.matches(owner.getItem(0), product) && machineInv.getItem(output).isEmpty(),
                            machine + " failed lateral extraction facing " + front);
                    owner.setItem(0, ItemStack.EMPTY);
                }
            } finally {
                clear(level, OWNER, TARGET);
            }
        }
    }

    private static void recordedTransfers(ServerLevel level) {
        var locations = new BlockPos[7];
        locations[6] = OWNER;
        for (Direction side : Direction.values()) {
            var p = OWNER.relative(side);
            check(level.isEmptyBlock(p), "occupied neighbor " + p);
            locations[side.get3DDataValue()] = p;
        }
        var plate = BuiltInRegistries.ITEM.getOptional(Identifier.parse("ic2:tin_plate")).orElseThrow();
        try (var reader = new BufferedReader(new InputStreamReader(
                AdvancedProbe.class.getResourceAsStream("upgrades.tsv"), StandardCharsets.UTF_8))) {
            reader.readLine();
            int observations = 0;
            for (String line; (line = reader.readLine()) != null;) {
                var fields = line.split("\t");
                int count = Integer.parseInt(fields[1]), mask = Integer.parseInt(fields[2]);
                boolean pull = fields[0].equals("pulling");
                var module = upgrade(fields[0], count);
                module.remove(DataComponents.CUSTOM_DATA);
                var owner = place(level, OWNER);
                owner.setItem(9, module);
                if (!pull) owner.setItem(0, new ItemStack(plate, count == 1 ? 1 : 17));
                for (int i = 0; i < 6; i++) if ((mask & (1 << i)) != 0) {
                    level.setBlockAndUpdate(locations[i], Blocks.DISPENSER.defaultBlockState());
                    if (pull) ((Container)level.getBlockEntity(locations[i])).setItem(0,
                            new ItemStack(plate, count == 1 ? 1 : 17));
                }
                Upgrades.operate(level, OWNER, owner, 9);
                for (int i = 0; i < 7; i++) {
                    int actual = level.getBlockEntity(locations[i]) instanceof Container c ? c.countItem(plate) : -1;
                    check(actual == Integer.parseInt(fields[i + 3]), "Forge row " + line + " at " + locations[i] + " got " + actual);
                }
                clear(level, locations);
                observations++;
            }
            check(observations == 15, "transfer reference size");
        } catch (IOException ex) {
            throw new AssertionError(ex);
        } finally {
            clear(level, locations);
        }
    }

    static void verify(ServerLevel level) {
        var far = TARGET.east();
        check(level.isEmptyBlock(OWNER) && level.isEmptyBlock(TARGET) && level.isEmptyBlock(far), "test area occupied");
        recordedTransfers(level);
        machineFaces(level);
        processPorts(level);
        try {
            var owner = place(level, OWNER);
            var chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
            int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
            level.setBlock(TARGET, chest.setValue(ChestBlock.TYPE, ChestType.LEFT), flags);
            level.setBlock(far, chest.setValue(ChestBlock.TYPE, ChestType.RIGHT), flags);
            var near = (Container)level.getBlockEntity(TARGET);
            var remote = (Container)level.getBlockEntity(far);
            for (int i = 0; i < near.getContainerSize(); i++) near.setItem(i, new ItemStack(Items.STONE, 64));
            owner.setItem(0, new ItemStack(Items.COAL, 5));
            owner.setItem(1, new ItemStack(Items.DIAMOND, 6));
            owner.setItem(9, configured(level, false));
            Upgrades.operate(level, OWNER, owner, 9);
            check(remote.countItem(Items.DIAMOND) == 4 && owner.countItem(Items.DIAMOND) == 2
                    && owner.countItem(Items.COAL) == 5 && near.countItem(Items.STONE) == 27 * 64, "double chest push");
            owner.setItem(9, configured(level, true));
            Upgrades.operate(level, OWNER, owner, 9);
            check(remote.isEmpty() && owner.countItem(Items.DIAMOND) == 6 && owner.countItem(Items.STONE) == 0,
                    "double chest pull");
        } finally {
            clear(level, OWNER, TARGET, far);
        }
    }

    static void nativeStorage(ServerLevel level, Supplier<ItemStack> stored, Consumer<Runnable> uncommitted) {
        var other = TARGET.south();
        check(level.isEmptyBlock(OWNER) && level.isEmptyBlock(TARGET) && level.isEmptyBlock(other), "foreign site busy");
        try {
            var owner = place(level, OWNER);
            level.setBlockAndUpdate(TARGET, FOREIGN.defaultBlockState());
            var wrongSide = place(level, other);
            wrongSide.setItem(0, new ItemStack(Items.DIAMOND, 2));
            check(ItemNeighbors.dispatch(level, other, Direction.NORTH, wrongSide, 0, 1, false) == 0,
                    "access through a closed face");
            var sample = new ItemStack(Items.DIAMOND, 9);
            CustomData.update(DataComponents.CUSTOM_DATA, sample, tag -> tag.putInt("batch", 345));
            owner.setItem(0, new ItemStack(Items.COAL, 3));
            owner.setItem(1, sample.copy());
            owner.setItem(9, configured(level, false));
            Runnable upgrade = () -> Upgrades.operate(level, OWNER, owner, 9);
            uncommitted.accept(upgrade);
            check(stored.get().isEmpty() && ItemStack.matches(owner.getItem(1), sample), "outer transaction");
            check(ItemNeighbors.dispatch(level, OWNER, Direction.EAST, owner, 1, 7, true) == 0
                    && stored.get().isEmpty() && ItemStack.matches(owner.getItem(1), sample), "partial full batch");
            var installed = owner.getItem(9).copy();
            afterStaging = () -> owner.setItem(9, ItemStack.EMPTY);
            upgrade.run();
            check(afterStaging == null && stored.get().isEmpty() && ItemStack.matches(owner.getItem(1), sample),
                    "filter removed during insertion");
            owner.setItem(9, installed);
            afterStaging = () -> level.setBlockAndUpdate(TARGET, Blocks.AIR.defaultBlockState());
            upgrade.run();
            check(afterStaging == null && stored.get().isEmpty() && ItemStack.matches(owner.getItem(1), sample),
                    "target replaced during insertion");
            level.setBlockAndUpdate(TARGET, FOREIGN.defaultBlockState());
            upgrade.run();
            check(ItemStack.matches(stored.get(), sample.copyWithCount(4)) && owner.countItem(Items.DIAMOND) == 5
                    && owner.countItem(Items.COAL) == 3, "filtered external insertion");
            upgrade.run();
            check(ItemStack.matches(stored.get(), sample.copyWithCount(5)) && owner.countItem(Items.DIAMOND) == 4,
                    "partial insertion");
            owner.setItem(9, configured(level, true));
            afterStaging = () -> owner.setItem(1, new ItemStack(Items.COAL, 2));
            for (int i = 2; i < 9; i++) owner.setItem(i, new ItemStack(Items.COAL, 64));
            upgrade.run();
            check(afterStaging == null && ItemStack.matches(stored.get(), sample.copyWithCount(5))
                    && owner.getItem(1).is(Items.COAL), "destination changed during extraction");
            owner.setItem(1, sample.copyWithCount(4));
            upgrade.run();
            check(ItemStack.matches(owner.getItem(1), sample.copyWithCount(8))
                    && ItemStack.matches(stored.get(), sample.copyWithCount(1)), "component-preserving pull");
            upgrade.run();
            check(ItemStack.matches(owner.getItem(1), sample) && stored.get().isEmpty(), "round trip");
        } finally {
            afterStaging = null;
            clear(level, OWNER, TARGET, other);
        }
    }
}
