package ic2test.cells;

import com.mojang.authlib.GameProfile;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Exercise the server-side menu API using the original 1.12.2 survey's slot sequence. */
final class MiningProbe {
    private static Item item(String path) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("ic2", path)).orElseThrow();
    }

    static void verify(ServerLevel level) {
        var target = new BlockPos(13, 211, 11);
        if (!level.isEmptyBlock(target)) throw new AssertionError("Mining probe occupied");
        try (var reader = new BufferedReader(new InputStreamReader(
                MiningProbe.class.getResourceAsStream("screens.tsv"), StandardCharsets.UTF_8))) {
            int checked = 0;
            for (String line; (line = reader.readLine()) != null;) {
                String[] fields = line.split("\t");
                String id = fields[0];
                if (!id.equals("pump") && !id.equals("miner") && !id.equals("advanced_miner")
                        && !id.equals("cropmatron") && !id.equals("crop_harvester")) continue;
                var player = new Player(level, new GameProfile(UUID.randomUUID(), "MiningTester")) {
                    @Override public GameType gameMode() { return GameType.SURVIVAL; }
                };
                player.setPos(13.5, 210, 8.5);
                var block = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("ic2", id)).orElseThrow();
                level.setBlockAndUpdate(target, block.defaultBlockState());
                var tile = (BaseContainerBlockEntity)level.getBlockEntity(target);
                var menu = tile.createMenu(1, player.getInventory(), player);
                if (menu == null || menu.slots.size() != Integer.parseInt(fields[4]))
                    throw new AssertionError("Mining menu size " + id);
                var points = fields[5].split(";");
                var slots = new HashSet<Integer>();
                for (int i = 0; i < menu.slots.size(); i++) {
                    var slot = menu.getSlot(i);
                    if (!points[i].startsWith(slot.x + "," + slot.y + ","))
                        throw new AssertionError(id + " slot " + i + " at " + slot.x + "," + slot.y);
                    if (slot.container == tile && !slots.add(slot.getContainerSlot()))
                        throw new AssertionError("Repeated slot in " + id);
                }
                if (slots.size() != menu.slots.size() - 36 || menu.clickMenuButton(player, 1))
                    throw new AssertionError("Unbound mining menu " + id);
                player.containerMenu = menu;
                if (!menu.stillValid(player) || menu.clickMenuButton(player, 3) || menu.clickMenuButton(player, -1))
                    throw new AssertionError("Invalid mining events: " + id);
                switch (id) {
                    case "miner" -> {
                        DrillProbe.verifyTools(level, target);
                        var extra = BuiltInRegistries.ITEM.getOptional(DrillProbe.ID).orElseThrow();
                        if (!menu.getSlot(39).mayPlace(new ItemStack(extra))
                                || menu.getSlot(39).mayPlace(new ItemStack(item("chainsaw"))))
                            throw new AssertionError("Third-party drill slot");
                        shift(player, menu, 0, 39, item("diamond_drill"), 1);
                        shift(player, menu, 0, 38, item("mining_pipe"), 12);
                        shift(player, menu, 0, 37, item("scanner"), 1);
                        shift(player, menu, 0, 40, item("ejector_upgrade"), 1);
                        shift(player, menu, 0, 41, Items.DIAMOND, 7);
                        if (menu.getSlot(36).mayPlace(new ItemStack(Items.REDSTONE)) || menu.clickMenuButton(player, 0))
                            throw new AssertionError("Unexpected basic miner controls");
                    }
                    case "advanced_miner" -> {
                        shift(player, menu, 0, 37, item("advanced_scanner"), 1);
                        shift(player, menu, 0, 38, item("overclocker_upgrade"), 3);
                        shift(player, menu, 0, 42, Items.DIAMOND, 5);
                        if (!menu.clickMenuButton(player, 1) || !menu.clickMenuButton(player, 2)
                                || tile.saveCustomOnly(level.registryAccess()).getIntOr("ic2Mode", -1) != 3)
                            throw new AssertionError("Whitelist and Silk Touch");
                        level.setBlockAndUpdate(target, block.defaultBlockState().setValue(BlockStateProperties.LIT, true));
                        if (!menu.clickMenuButton(player, 0) || menu.clickMenuButton(player, 1) || menu.clickMenuButton(player, 2))
                            throw new AssertionError("Switching modes while running");
                    }
                    case "cropmatron", "crop_harvester" -> {
                        boolean matron = id.equals("cropmatron");
                        int first = menu.slots.size() - 4;
                        shift(player, menu, 0, first, item(matron ? "pulling_upgrade" : "ejector_upgrade"), 2);
                        shift(player, menu, 0, first, item("energy_storage_upgrade"), 3);
                        if (menu.getSlot(first).mayPlace(new ItemStack(item("overclocker_upgrade")))
                                || menu.getSlot(36).mayPlace(new ItemStack(Items.REDSTONE)) != matron)
                            throw new AssertionError("Farm battery or upgrade input");
                        if (matron) {
                            shift(player, menu, 0, 36, Items.REDSTONE, 3);
                            shift(player, menu, 0, 37, item("fertilizer"), 19);
                            shift(player, menu, 0, 44, item("weed_ex_cell"), 2);
                            shift(player, menu, 0, 44, item("weed_ex_bucket"), 1);
                            shift(player, menu, 0, 46, Items.WATER_BUCKET, 1);
                            if (menu.getSlot(45).mayPlace(new ItemStack(Items.BUCKET))
                                    || menu.getSlot(47).mayPlace(new ItemStack(item("fluid_cell"))))
                                throw new AssertionError("Farm tank output accepts empty cells");
                        } else shift(player, menu, 0, 37, Items.CARROT, 12);
                        var sided = (net.minecraft.world.WorldlyContainer)tile;
                        var upgrade = new ItemStack(item("transformer_upgrade"));
                        menu.getSlot(first).set(upgrade);
                        int index = menu.getSlot(first).getContainerSlot();
                        if (sided.canTakeItemThroughFace(index, upgrade, Direction.DOWN)
                                || sided.canPlaceItemThroughFace(index, upgrade, Direction.UP))
                            throw new AssertionError("Farm module exposed to automation");
                        var battery = new ItemStack(item("advanced_re_battery"));
                        CustomData.update(DataComponents.CUSTOM_DATA, battery, tag -> tag.putInt("ic2Charge", 500));
                        if (menu.getSlot(36).mayPlace(battery)) throw new AssertionError("Unexpected T2 farm battery");
                        tile.clearContent();
                    }
                    case "pump" -> {
                        shift(player, menu, 7, 0, item("fluid_cell"), 3);
                        shift(player, menu, 7, 3, item("fluid_ejector_upgrade"), 1);
                        if (menu.getSlot(1).mayPlace(new ItemStack(Items.WATER_BUCKET)) || menu.clickMenuButton(player, 0))
                            throw new AssertionError("Unexpected pump insertion");
                    }
                }
                player.setPos(90, 210, 90);
                if (menu.stillValid(player) || menu.clickMenuButton(player, 0)) throw new AssertionError("Remote access");
                player.containerMenu = player.inventoryMenu;
                level.setBlockAndUpdate(target, Blocks.AIR.defaultBlockState());
                checked++;
            }
            if (checked != 5) throw new AssertionError("Missing original mining or farm layout");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            level.setBlockAndUpdate(target, Blocks.AIR.defaultBlockState());
        }
    }

    private static void shift(Player player, AbstractContainerMenu menu, int source, int destination, Item item, int count) {
        player.getInventory().clearContent();
        menu.getSlot(source).set(new ItemStack(item, count));
        if (menu.quickMoveStack(player, source).isEmpty() || menu.getSlot(source).hasItem()
                || !menu.getSlot(destination).getItem().is(item) || menu.getSlot(destination).getItem().getCount() != count
                || menu.quickMoveStack(player, destination).isEmpty() || menu.getSlot(destination).hasItem()
                || player.getInventory().countItem(item) != count)
            throw new AssertionError("Shift-click failed or duplicated " + item + " in " + destination);
    }

    private static int number(ItemStack stack, String key) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getIntOr(key, 0);
    }

    static void verifyAnalyzers(ServerLevel level) {
        analyzer(level, InteractionHand.MAIN_HAND);
        analyzer(level, InteractionHand.OFF_HAND);
    }

    private static void analyzer(ServerLevel level, InteractionHand hand) {
        var player = new HandheldProbe.Viewer(level);
        var other = new ItemStack(item("cropnalyzer"));
        var spare = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        player.setItemInHand(spare, other);
        var tool = new ItemStack(item("cropnalyzer"));
        CustomData.update(DataComponents.CUSTOM_DATA, tool, tag -> tag.putInt("ic2Charge", 9));
        player.use(hand, tool);
        var menu = player.containerMenu;
        if (menu == null || !menu.stillValid(player) || menu.slots.size() != 39
                || menu.getSlot(0).x != 8 || menu.getSlot(1).x != 41 || menu.getSlot(2).x != 152
                || menu.getSlot(3).y != 141 || menu.getSlot(38).y != 199)
            throw new AssertionError("Cropnalyzer layout");
        player.containerMenu = menu;
        int locked = hand == InteractionHand.MAIN_HAND ? player.getInventory().getSelectedSlot() : 40;
        menu.clicked(0, locked, ContainerInput.SWAP, player);
        if (player.getItemInHand(hand) != tool || menu.getSlot(0).hasItem()
                || locked < 9 && !menu.quickMoveStack(player, 30 + locked).isEmpty())
            throw new AssertionError("Cropnalyzer held slot moved");
        var bag = new ItemStack(item("crop_seed_bag"));
        CustomData.update(DataComponents.CUSTOM_DATA, bag, tag -> {
            tag.putString("crop", "wheat");
            tag.putInt("growth", 17);
        });
        menu.getSlot(3).set(bag);
        if (menu.getSlot(1).mayPlace(bag) || menu.getSlot(0).mayPlace(tool)
                || menu.quickMoveStack(player, 3).isEmpty() || !menu.getSlot(0).hasItem() || menu.getSlot(3).hasItem())
            throw new AssertionError("Cropnalyzer seed placement");
        menu.broadcastChanges();
        if (number(tool, "ic2Charge") != 9) throw new AssertionError("Analyzed in the opening tick");
        player.tickCount++;
        menu.broadcastChanges();
        if (number(tool, "ic2Charge") != 0 || menu.getSlot(1).hasItem() || !menu.getSlot(0).hasItem())
            throw new AssertionError("Cropnalyzer insufficient charge");
        var battery = new ItemStack(item("re_battery"));
        CustomData.update(DataComponents.CUSTOM_DATA, battery, tag -> tag.putInt("ic2Charge", 400));
        menu.getSlot(3).set(battery);
        if (menu.quickMoveStack(player, 3).isEmpty()) throw new AssertionError("Cropnalyzer charge slot");
        menu.broadcastChanges();
        if (number(menu.getSlot(2).getItem(), "ic2Charge") != 400 || menu.getSlot(1).hasItem())
            throw new AssertionError("Cropnalyzer double tick");
        player.tickCount++;
        menu.broadcastChanges();
        if (number(menu.getSlot(2).getItem(), "ic2Charge") != 300 || number(tool, "ic2Charge") != 90
                || menu.getSlot(0).hasItem() || number(menu.getSlot(1).getItem(), "scan") != 1
                || number(menu.getSlot(1).getItem(), "growth") != 17)
            throw new AssertionError("Cropnalyzer first pass");
        var reloaded = tool.copy();
        player.setItemInHand(hand, reloaded);
        if (menu.stillValid(player) || !menu.quickMoveStack(player, 1).isEmpty())
            throw new AssertionError("Cropnalyzer stale menu");
        player.use(hand, reloaded);
        menu = player.containerMenu;
        if (number(menu.getSlot(1).getItem(), "scan") != 1 || number(menu.getSlot(2).getItem(), "ic2Charge") != 300)
            throw new AssertionError("Cropnalyzer did not preserve contents");
        var extra = bag.copy();
        menu.getSlot(0).set(extra);
        player.tickCount++;
        menu.broadcastChanges();
        if (number(menu.getSlot(0).getItem(), "scan") != 0 || number(reloaded, "ic2Charge") != 190)
            throw new AssertionError("Cropnalyzer overwrote a blocked output");
        if (menu.quickMoveStack(player, 1).isEmpty() || menu.quickMoveStack(player, 0).isEmpty()
                || player.getInventory().countItem(item("crop_seed_bag")) != 2)
            throw new AssertionError("Cropnalyzer seed conservation");
        if (player.getItemInHand(spare) != other || number(other, "ic2Charge") != 0
                || other.get(DataComponents.CONTAINER).nonEmptyItems().iterator().hasNext())
            throw new AssertionError("Cropnalyzer in the wrong hand changed");
    }

    private MiningProbe() {}
}
