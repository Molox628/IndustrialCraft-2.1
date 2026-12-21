package ic2test.cells;

import com.mojang.authlib.GameProfile;
import dev.architectury.event.events.common.CommandRegistrationEvent;
import dev.architectury.event.events.common.InteractionEvent;
import java.util.OptionalInt;
import java.util.UUID;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/** A local viewer intercepts the normal menu opening and data-slot updates without a network connection.
 * The IC2 classes, registries, codecs and energy-network internals are not on this consumer's classpath. */
final class HandheldProbe {
    private static final BlockPos TARGET = new BlockPos(5, 211, 11);
    private static Viewer meter;

    static final class Viewer extends ServerPlayer implements ContainerListener {
        final int[] data = new int[64];
        String issue = "";
        Viewer(ServerLevel level) {
            super(level.getServer(), level, new GameProfile(UUID.randomUUID(), "HandheldTester"),
                    ClientInformation.createDefault());
            setPos(5.5, 211, 10.5);
        }
        @Override public GameType gameMode() { return GameType.SURVIVAL; }
        @Override public OptionalInt openMenu(MenuProvider provider) {
            var menu = provider.createMenu(1, getInventory(), this);
            if (menu == null) {
                issue = "Menu creation refused";
                return OptionalInt.empty();
            }
            containerMenu = menu;
            menu.addSlotListener(this);
            return OptionalInt.of(1);
        }
        @Override public void slotChanged(AbstractContainerMenu menu, int slot, ItemStack stack) {}
        @Override public void dataChanged(AbstractContainerMenu menu, int index, int value) { data[index] = value & 65535; }
        @Override public void sendOverlayMessage(Component message) {
            issue = "Unexpected overlay " + message.getString();
        }
        long number(int start) {
            long value = 0;
            for (int i = 0; i < 4; i++) value |= (long)data[start + i] << (i * 16);
            return value;
        }
        void expect(int mode, double sample) {
            containerMenu.broadcastChanges();
            check(data[0] == mode && number(1) == 1 && Double.longBitsToDouble(number(5)) == sample
                    && Double.longBitsToDouble(number(9)) == sample && Double.longBitsToDouble(number(13)) == sample,
                    "Meter mode " + data[0] + ", count " + number(1) + ", reading " + Double.longBitsToDouble(number(5)));
        }
        void use(InteractionHand hand, ItemStack tool) {
            setItemInHand(hand, tool);
            tool.getItem().use(level(), this, hand);
            check(containerMenu != inventoryMenu && containerMenu.stillValid(this), "No held menu for " + tool);
        }
    }

    static void register() {
        CommandRegistrationEvent.EVENT.register((dispatcher, build, selection) -> {
            dispatcher.register(Commands.literal("ic2_check_configured_ores").executes(context -> {
                try {
                    configuredScan(context.getSource().getLevel());
                } catch (RuntimeException | AssertionError e) {
                    e.printStackTrace();
                    context.getSource().sendFailure(Component.literal("IC2 ore probe failed: " + e));
                    return 0;
                }
                context.getSource().sendSuccess(() -> Component.literal("IC2_ORES_PASS"), false);
                return 1;
            }));
            for (int i = 0; i <= 6; i++) {
                int step = i;
                dispatcher.register(Commands.literal("ic2_check_handheld_" + step).executes(context -> {
                    try {
                        run(context.getSource().getLevel(), step);
                    } catch (RuntimeException | AssertionError e) {
                        e.printStackTrace();
                        context.getSource().sendFailure(Component.literal("IC2 handheld probe failed: " + e));
                        return 0;
                    }
                    context.getSource().sendSuccess(() -> Component.literal("IC2_HANDHELD_PASS_" + step), false);
                    return 1;
                }));
            }
        });
    }
    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
    private static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("ic2", id)).orElseThrow());
    }

    private static void run(ServerLevel level, int step) {
        if (step == 0) {
            for (var hand : InteractionHand.values()) {
                box(level, hand, false);
                box(level, hand, true);
            }
            scan(level, false);
            scan(level, true);
            meter = new Viewer(level);
            meter.setItemInHand(InteractionHand.MAIN_HAND, item("meter"));
            check(InteractionEvent.RIGHT_CLICK_BLOCK.invoker().click(meter, InteractionHand.MAIN_HAND, TARGET,
                    Direction.NORTH).isTrue(), "Meter failed to select a cable");
            return;
        }
        check(meter != null && meter.level() == level, "No meter viewer");
        check(meter.containerMenu != meter.inventoryMenu, "Meter not open. " + meter.issue);
        var menu = meter.containerMenu;
        if (step == 6) {
            check(!menu.stillValid(meter) && !menu.clickMenuButton(meter, 0), "Removed cable still observable");
            meter = null;
            return;
        }
        check(menu.slots.size() == 36 && menu.getSlot(0).y == 136 && menu.getSlot(35).y == 194,
                "Meter inventory coordinates");
        check(!menu.clickMenuButton(meter, 5) && !menu.clickMenuButton(meter, -1), "Unexpected meter event");
        // Three bare iron cables drop two EU. Both sides of the observed cable must report thirty.
        meter.expect(Math.min(step - 1, 3), switch (step) { case 1, 2 -> 30; case 4 -> 1; default -> 0; });
        if (step < 5) {
            check(menu.clickMenuButton(meter, step), "Meter transition " + step);
            menu.broadcastChanges();
            check(meter.number(1) == 0 && meter.number(5) == 0, "Stale sample after a mode change");
        }
    }

    private static void box(ServerLevel level, InteractionHand hand, boolean shielded) {
        var player = new Viewer(level);
        var box = item(shielded ? "containment_box" : "tool_box");
        player.use(hand, box);
        var menu = player.containerMenu;
        int size = shielded ? 12 : 9;
        check(menu.slots.size() == size + 36, "Box size");
        for (int i = 0; i < size; i++) {
            var slot = menu.getSlot(i);
            check(slot.x == (shielded ? 53 + i % 4 * 18 : 8 + i * 18)
                    && slot.y == (shielded ? 19 + i / 4 * 18 : 41), "Box slot " + i);
        }
        int locked = hand == InteractionHand.MAIN_HAND ? player.getInventory().getSelectedSlot() : 40;
        menu.clicked(0, locked, ContainerInput.SWAP, player);
        check(player.getItemInHand(hand) == box && !menu.getSlot(0).hasItem(), "Moved held box");
        check(!menu.getSlot(0).mayPlace(box) && !menu.getSlot(0).mayPlace(new ItemStack(Items.DIAMOND_PICKAXE)),
                "Nested or unboxable tool accepted");
        var rejected = item(shielded ? "lithium_fuel_rod" : "quantum_helmet");
        menu.getSlot(size).set(rejected);
        check(menu.quickMoveStack(player, size).isEmpty() && menu.getSlot(size).getItem() == rejected,
                "Invalid shift-click changed inventory");
        var goods = item(shielded ? "tiny_plutonium" : "insulated_copper_cable");
        goods.setCount(17);
        menu.getSlot(size).set(goods);
        check(!menu.quickMoveStack(player, size).isEmpty() && !menu.getSlot(size).hasItem()
                && menu.getSlot(0).getItem().getCount() == 17, "Storage transfer");
        if (!shielded) {
            var battery = item("charging_re_battery");
            check(!menu.getSlot(0).mayPlace(battery), "Active charging battery accepted");
            CustomData.update(DataComponents.CUSTOM_DATA, battery, tag -> tag.putInt("ic2Mode", 1));
            check(menu.getSlot(0).mayPlace(battery), "Disabled charging battery refused");
        }
        var copy = box.copy();
        player.setItemInHand(hand, copy);
        check(!menu.stillValid(player) && menu.quickMoveStack(player, 0).isEmpty(), "Stale box view");
        player.use(hand, copy);
        menu = player.containerMenu;
        check(!menu.quickMoveStack(player, 0).isEmpty() && !menu.getSlot(0).hasItem()
                && player.getInventory().countItem(goods.getItem()) == 17, "Box reopened with different contents");
    }

    private static void configuredScan(ServerLevel level) {
        for (String id : new String[]{"scanner", "advanced_scanner"}) {
            var player = new Viewer(level);
            var scanner = item(id);
            CustomData.update(DataComponents.CUSTOM_DATA, scanner, tag -> tag.putInt("ic2Charge", 500));
            player.use(InteractionHand.MAIN_HAND, scanner);
            var found = new java.util.HashMap<net.minecraft.world.item.Item,Integer>();
            for (int i = 0; i < 40; i += 4) {
                int count = player.data[i + 2] | player.data[i + 3] << 16;
                if (count > 0) found.put(BuiltInRegistries.ITEM.byId(player.data[i] | player.data[i + 1] << 16), count);
            }
            check(found.equals(java.util.Map.of(Items.GRANITE, 1, Items.ACACIA_LOG, 1, Items.OAK_PLANKS, 1,
                    Items.CLAY_BALL, 4, Items.COBBLESTONE, 108, item("bronze_block").getItem(), 1)), id + " " + found);
        }
    }

    private static void scan(ServerLevel level, boolean advanced) {
        var player = new Viewer(level);
        var scanner = item(advanced ? "advanced_scanner" : "scanner");
        int cost = advanced ? 250 : 50;
        CustomData.update(DataComponents.CUSTOM_DATA, scanner, tag -> tag.putInt("ic2Charge", cost + 11));
        var origin = player.blockPosition();
        var ores = new BlockPos[]{origin.above(6), origin.below(6), origin.east(2), origin.above(12),
                origin.above(11), origin.below(11), origin.above(13)};
        for (var pos : ores) check(level.isEmptyBlock(pos), "Occupied scanner probe " + pos);
        try {
            for (int i = 0; i < ores.length; i++)
                level.setBlockAndUpdate(ores[i], (i < 2 ? Blocks.DIAMOND_ORE : i == 2 ? Blocks.IRON_ORE
                        : i == 6 ? Blocks.COAL_ORE : Blocks.GOLD_ORE).defaultBlockState());
            player.use(InteractionHand.MAIN_HAND, scanner);
            var menu = player.containerMenu;
            check(menu.slots.size() == 36 && menu.getSlot(0).y == 149 && menu.getSlot(35).y == 207,
                    "Scanner inventory coordinates");
            check(scanner.get(DataComponents.CUSTOM_DATA).copyTag().getIntOr("ic2Charge", 0) == 11, "Scanner energy");
            check(player.data[2] == (advanced ? 3 : 2) && player.data[6] == (advanced ? 2 : 1)
                    && player.data[10] == (advanced ? 1 : 0) && player.data[14] == 0, "Scanner inclusion or sorting");
            int first = player.data[0] | player.data[1] << 16;
            check(BuiltInRegistries.ITEM.byId(first) == (advanced ? Items.GOLD_ORE : Items.DIAMOND_ORE),
                    "Scanner first row");
            check(!menu.clickMenuButton(player, 0), "Meter modes exposed on scanner");

            var wearer = new Viewer(level);
            var empty = item(advanced ? "advanced_scanner" : "scanner");
            var pack = item(advanced ? "advanced_batpack" : "batpack");
            CustomData.update(DataComponents.CUSTOM_DATA, pack, tag -> tag.putInt("ic2Charge", cost + 17));
            if (advanced) {
                var underTier = item("batpack");
                CustomData.update(DataComponents.CUSTOM_DATA, underTier, tag -> tag.putInt("ic2Charge", 300));
                wearer.setItemSlot(EquipmentSlot.CHEST, underTier);
                wearer.setItemInHand(InteractionHand.MAIN_HAND, empty);
                empty.use(level, wearer, InteractionHand.MAIN_HAND);
                check(wearer.containerMenu == wearer.inventoryMenu && charge(empty) == 0 && charge(underTier) == 300,
                        "OV scanner drew EU from a tier 1 pack");
            }
            wearer.setItemSlot(EquipmentSlot.CHEST, pack);
            wearer.use(InteractionHand.MAIN_HAND, empty);
            check(charge(empty) == 17 && charge(pack) == 0, "First scan from pack");
        } finally {
            for (var pos : ores) level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        }
    }
    private static int charge(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getIntOr("ic2Charge", 0);
    }
    private HandheldProbe() {}
}
