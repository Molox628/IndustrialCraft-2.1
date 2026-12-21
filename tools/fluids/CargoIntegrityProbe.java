package ic2test.cells;

import com.mojang.authlib.GameProfile;
import dev.architectury.event.events.common.CommandRegistrationEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.stats.Stat;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;

import static net.minecraft.world.InteractionHand.*;
import static net.minecraft.world.inventory.ContainerInput.*;
import static net.minecraft.world.inventory.AbstractContainerMenu.getQuickcraftMask;

/** Server-side fixture for a disposable local world. No client, sockets or player save files. */
final class CargoIntegrityProbe {
    static final AABB AREA = new AABB(4, 312, 4, 12, 320, 12);

    static final class Actor extends ServerPlayer {
        Actor(ServerLevel world, String name) {
            super(world.getServer(), world, new GameProfile(UUID.randomUUID(), name), ClientInformation.createDefault());
            setPos(8.5, 315.0, 8.5);
            // Vanilla sends an inventory packet when closing a menu with an occupied cursor.
            // Keep the actual close, inventory and drop code, consuming outgoing packets locally.
            connection = new ServerGamePacketListenerImpl(world.getServer(), new net.minecraft.network.Connection(PacketFlow.SERVERBOUND),
                    this, CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override public void send(Packet<?> packet) {}
            };
        }
        @Override public GameType gameMode() { return GameType.SURVIVAL; }
        @Override public void awardStat(Stat<?> stat, int amount) {}
        AbstractContainerMenu open(InteractionHand hand) {
            require(containerMenu == inventoryMenu, "opening over prior view");
            var selected = getItemInHand(hand);
            selected.getItem().use(level(), this, hand);
            require(containerMenu != inventoryMenu && containerMenu.stillValid(this), "open " + selected);
            return containerMenu;
        }
        void swapHands() {
            var main = getMainHandItem();
            var off = getOffhandItem();
            setItemInHand(MAIN_HAND, off);
            setItemInHand(OFF_HAND, main);
        }
        void pickUp(ItemEntity drop) {
            // Only the pickup delay is skipped. Inventory insertion and entity removal are vanilla.
            drop.setNoPickUpDelay();
            drop.playerTouch(this);
            require(drop.isRemoved(), "pickup left the item in the world");
        }
    }

    private final ServerLevel level;
    private final Actor alice, bob;
    private final Item container;
    private final ItemStack template;
    private final int size;
    private final InteractionHand hand;
    private int expectedBoxes, expectedCargo, observedBoxes, observedCargo, balances;

    private CargoIntegrityProbe(ServerLevel level, boolean shielded, InteractionHand hand) {
        this.level = level;
        this.hand = hand;
        size = shielded ? 12 : 9;
        container = item(shielded ? "containment_box" : "tool_box");
        template = new ItemStack(item(shielded ? "tiny_plutonium" : "insulated_copper_cable"));
        template.set(DataComponents.CUSTOM_NAME, Component.literal("Batch 174"));
        alice = new Actor(level, "CargoAlice");
        bob = new Actor(level, "CargoBob");
    }

    static Item item(String id) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.parse("ic2:" + id)).orElseThrow();
    }

    static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError("Cargo: " + reason);
    }

    private ItemStack newBox() {
        expectedBoxes++;
        return new ItemStack(container);
    }

    private ItemStack newCargo(int count) {
        expectedCargo += count;
        return template.copyWithCount(count);
    }

    private List<ItemEntity> drops() {
        return level.getEntitiesOfClass(ItemEntity.class, AREA, drop -> !drop.isRemoved());
    }

    private ItemEntity drop(Item type, int count) {
        var world = drops();
        require(world.size() == 1, "expected one dropped stack, found " + world.size());
        var stack = world.getFirst().getItem();
        require(stack.is(type) && stack.getCount() == count, "unexpected drop " + stack + " wanted " + count);
        return world.getFirst();
    }

    // The cargo slots mirror the physical container component. Count only physical stacks,
    // all live cursors, and world drops. Including the view would count every stored item twice.
    private void count(ItemStack stack) {
        if (stack.isEmpty() || stack.is(Items.STONE)) return;
        if (stack.is(container)) {
            require(stack.getCount() == 1, "stacked container");
            observedBoxes++;
            stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY)
                    .nonEmptyItemCopyStream().forEach(this::count);
        } else {
            require(ItemStack.isSameItemSameComponents(stack, template), "lost cargo identity " + stack);
            require(stack.getCount() > 0 && stack.getCount() <= stack.getMaxStackSize(), "oversized cargo " + stack);
            observedCargo += stack.getCount();
        }
    }

    private void balance(String stage) {
        observedBoxes = observedCargo = 0;
        for (var owner : List.of(alice, bob)) {
            var inv = owner.getInventory();
            for (int i = 0; i < inv.getContainerSize(); ++i) count(inv.getItem(i));
            count(owner.containerMenu.getCarried());
        }
        for (var drop : drops()) count(drop.getItem());
        require(observedBoxes == expectedBoxes && observedCargo == expectedCargo,
                stage + " expected " + expectedBoxes + "/" + expectedCargo + " observed "
                        + observedBoxes + "/" + observedCargo);
        balances++;
    }

    private AbstractContainerMenu load(Actor player, InteractionHand hand) {
        player.setItemInHand(hand, newBox());
        player.getInventory().setItem(9, newCargo(17));
        var menu = player.open(hand);
        require(menu.slots.size() == size + 36, "slot layout");
        menu.clicked(size, 0, QUICK_MOVE, player);
        require(menu.getSlot(0).getItem().getCount() == 17 && !menu.getSlot(size).hasItem(), "load by shift-click");
        balance("loaded");
        return menu;
    }

    private void stale(AbstractContainerMenu menu, Actor actor) {
        var cursor = menu.getCarried().copy();
        var before = menu.getSlot(0).getItem().copy();
        menu.clicked(0, 0, THROW, actor);
        menu.clicked(0, 0, PICKUP, actor);
        require(menu.quickMoveStack(actor, 0).isEmpty() && ItemStack.matches(cursor, menu.getCarried())
                && ItemStack.matches(before, menu.getSlot(0).getItem()), "unauthorized view changed");
        balance("stale view");
    }

    private void closeWithCursor(int room) {
        var menu = load(alice, hand);
        var inv = alice.getInventory();
        if (room < 9) {
            for (int i = 0; i < 36; i++)
                if (inv.getItem(i).isEmpty()) inv.setItem(i, new ItemStack(Items.STONE, 64));
            if (room > 0) inv.setItem(9, newCargo(64 - room));
        }
        menu.clicked(0, 1, PICKUP, alice);
        require(menu.getCarried().getCount() == 9 && menu.getSlot(0).getItem().getCount() == 8, "right click split");
        balance("carried half");
        inv.setSelectedSlot(3);
        if (hand == OFF_HAND) {
            require(menu.stillValid(alice), "offhand view lost on hotbar scroll");
            alice.swapHands();
        }
        require(!menu.stillValid(alice), "view not invalidated");
        stale(menu, alice);
        alice.closeContainer();
        require(menu.getCarried().isEmpty() && alice.containerMenu == alice.inventoryMenu, "cursor not returned");
        balance("closed");
        stale(menu, alice);
        alice.closeContainer();
        balance("second close");
        if (room < 9) {
            if (room > 0) require(inv.getItem(9).getCount() == 64, "partial merge on close");
            bob.pickUp(drop(template.getItem(), 9 - room));
        }
        require(drops().isEmpty(), "unexpected remainder");
        require(alice.getInventory().countItem(template.getItem()) == (room == 9 ? 9 : room == 0 ? 0 : 64),
                "wrong player received cursor");
        balance("cursor remainder collected");
    }

    private void transfer() {
        var a = load(alice, hand);
        var b = load(bob, MAIN_HAND);
        var source = alice.getItemInHand(hand);
        var other = bob.getMainHandItem();
        require(source != other && ItemStack.matches(source, other), "need independent equal boxes");
        require(!a.stillValid(bob) && !b.stillValid(alice), "cross-player authorization");
        stale(a, bob);
        stale(b, alice);
        bob.closeContainer();
        // Reopen the first box after both players have closed and transferred one physical item.
        bob.getInventory().setSelectedSlot(1);
        alice.closeContainer();
        if (hand == OFF_HAND) alice.swapHands();
        alice.drop(true);
        require(alice.getMainHandItem().isEmpty(), "box not dropped");
        balance("box drop");
        bob.pickUp(drop(container, 1));
        balance("box pickup");
        require(bob.getInventory().getItem(0) == other && bob.getInventory().getItem(1).is(container),
                "second box replaced the first");
        var received = bob.open(MAIN_HAND);
        require(received.getSlot(0).getItem().getCount() == 17, "missing transferred goods");
        stale(a, alice);
        stale(a, bob);
        stale(b, bob);
        received.clicked(0, 0, QUICK_MOVE, bob);
        require(!received.getSlot(0).hasItem(), "transferred cargo not removable");
        bob.closeContainer();
        balance("unloaded received box");
        bob.getInventory().setSelectedSlot(0);
        var original = bob.open(MAIN_HAND);
        require(original.getSlot(0).getItem().getCount() == 17, "mutated equal box");
        original.clicked(0, 0, QUICK_MOVE, bob);
        bob.closeContainer();
        balance("both boxes emptied");
        require(bob.getInventory().countItem(template.getItem()) == 34 && drops().isEmpty(), "second pickup total");
    }

    private void identicalInHands() {
        var first = load(alice, hand);
        alice.closeContainer();
        var secondHand = hand == MAIN_HAND ? OFF_HAND : MAIN_HAND;
        var second = load(alice, secondHand);
        require(ItemStack.matches(alice.getMainHandItem(), alice.getOffhandItem()), "boxes differ");
        alice.swapHands();
        require(!second.stillValid(alice), "equal replacement trusted");
        stale(second, alice);
        alice.closeContainer();
        var fresh = alice.open(hand);
        stale(first, alice);
        fresh.clicked(0, 0, QUICK_MOVE, alice);
        alice.closeContainer();
        balance("equal hand replacement");
        require(alice.getInventory().countItem(template.getItem()) == 17, "wrong goods after hand swap");
    }

    private void dragAndThrow() {
        alice.setItemInHand(hand, newBox());
        alice.getInventory().setItem(9, newCargo(17));
        var menu = alice.open(hand);
        if (hand == MAIN_HAND) {
            var locked = size + 27;
            menu.clicked(locked, 0, THROW, alice);
            menu.clicked(locked, 1, THROW, alice);
            require(drops().isEmpty() && menu.stillValid(alice), "locked Q or Ctrl+Q");
        }
        menu.clicked(size, 0, PICKUP, alice);
        menu.clicked(-999, getQuickcraftMask(0, 0), QUICK_CRAFT, alice);
        for (int slot : new int[]{0, 1}) menu.clicked(slot, getQuickcraftMask(1, 0), QUICK_CRAFT, alice);
        menu.clicked(-999, getQuickcraftMask(2, 0), QUICK_CRAFT, alice);
        require(menu.getSlot(0).getItem().getCount() == 8 && menu.getSlot(1).getItem().getCount() == 8
                && menu.getCarried().getCount() == 1, "drag split");
        balance("drag");
        menu.clicked(2, 0, PICKUP_ALL, alice);
        require(menu.getCarried().getCount() == 17, "double click gathering");
        balance("gather");
        menu.clicked(-999, 1, PICKUP, alice);
        bob.pickUp(drop(template.getItem(), 1));
        balance("outside click");
        menu.clicked(0, 0, PICKUP, alice);
        menu.clicked(0, 0, THROW, alice);
        bob.pickUp(drop(template.getItem(), 1));
        balance("Q");
        menu.clicked(0, 1, THROW, alice);
        bob.pickUp(drop(template.getItem(), 15));
        balance("Ctrl+Q");
        alice.closeContainer();
        require(bob.getInventory().countItem(template.getItem()) == 17, "collected drop count");
        balance("closed empty box");
    }

    private ItemStack roundTrip(ItemStack box) {
        var ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        var saved = ItemStack.CODEC.encodeStart(ops, box).getOrThrow();
        var restored = ItemStack.CODEC.parse(ops, saved).getOrThrow();
        require(restored != box && ItemStack.matches(restored, box), "codec round trip");
        alice.setItemInHand(hand, restored);
        return restored;
    }

    private void visible(AbstractContainerMenu menu, int[] expected) {
        require(menu.slots.size() == size + 36, "legacy data changed the visible menu");
        for (int i = 0; i < size; ++i)
            require(menu.getSlot(i).getItem().getCount() == expected[i],
                    "legacy slot " + i + " expected " + expected[i] + " found " + menu.getSlot(i).getItem());
        matchView(alice.getItemInHand(hand), menu, size, -1);
        balance("legacy visible slots");
    }

    private void legacyTail(boolean full) {
        var box = newBox();
        var old = new ArrayList<>(Collections.nCopies(27, ItemStack.EMPTY));
        int[] expected = new int[size];
        // Slot 2 is also occupied in the sparse case. Existing visible stacks must not
        // be shifted or merged even though the displaced stack has matching components.
        for (int i = 0; i < size; i++) {
            if (!full && i != 0 && i != 2) continue;
            expected[i] = i == 0 ? 17 : i + 2;
            old.set(i, newCargo(expected[i]));
        }
        old.set(26, newCargo(23));
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(old));
        alice.setItemInHand(hand, box);
        var first = alice.open(hand);
        if (!full) expected[1] = 23;
        visible(first, expected);
        if (full) {
            first.clicked(1, 0, QUICK_MOVE, alice);
            expected[1] = 0;
            visible(first, expected);
            require(alice.getInventory().countItem(template.getItem()) == 3, "wrong full-box withdrawal");
        }
        alice.closeContainer();
        box = roundTrip(box);
        var recovered = alice.open(hand);
        expected[1] = 23;
        visible(recovered, expected);
        stale(first, alice);
        recovered.clicked(1, 0, QUICK_MOVE, alice);
        expected[1] = 0;
        visible(recovered, expected);
        alice.closeContainer();
        box = roundTrip(box);
        var reopened = alice.open(hand);
        visible(reopened, expected);
        require(reopened.quickMoveStack(alice, 1).isEmpty(), "replayed recovered cargo");
        reopened.clicked(0, 0, QUICK_MOVE, alice);
        expected[0] = 0;
        visible(reopened, expected);
        alice.closeContainer();
        roundTrip(box);
        var last = alice.open(hand);
        visible(last, expected);
        require(alice.getInventory().countItem(template.getItem()) == (full ? 43 : 40), "legacy pickup total");
        alice.closeContainer();
        balance("legacy no replay");
        System.out.println("IC2_CARGO_LEGACY_PASS " + BuiltInRegistries.ITEM.getKey(container)
                + " " + hand + " full=" + full + " slots=" + size + " recovered=23");
    }

    // An item leaves the hand before the menu's close callback. The old menu still owns the
    // cursor, while another actor can already pick up and open the actual box.
    private void handoffBeforeClose(boolean disconnect) {
        var old = load(alice, hand);
        old.clicked(0, 1, PICKUP, alice);
        require(old.getCarried().getCount() == 9, "expected half on cursor");
        if (hand == OFF_HAND) alice.swapHands();
        alice.drop(true);
        require(!old.stillValid(alice), "dropped box authorized");
        balance("dropped before close");
        bob.pickUp(drop(container, 1));
        var received = bob.open(MAIN_HAND);
        require(received.getSlot(0).getItem().getCount() == 8, "picked up old snapshot");
        stale(old, alice);
        stale(old, bob);
        received.clicked(0, 0, QUICK_MOVE, bob);
        balance("unloaded while former owner carries half");
        if (disconnect) alice.disconnect();
        alice.closeContainer();
        require(old.getCarried().isEmpty(), "cursor survived close");
        balance("late close");
        if (disconnect) bob.pickUp(drop(template.getItem(), 9));
        stale(old, alice);
        bob.closeContainer();
        require(drops().isEmpty() && bob.getInventory().countItem(template.getItem()) == (disconnect ? 17 : 8)
                && alice.getInventory().countItem(template.getItem()) == (disconnect ? 0 : 9), "bad owner totals");
        var again = bob.open(MAIN_HAND);
        require(!again.getSlot(0).hasItem(), "late close wrote back old cargo");
        bob.closeContainer();
        balance("late close and reopen");
    }

    private static void matchView(ItemStack held, AbstractContainerMenu menu, int slots, int step) {
        var captured = held.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).itemCopies().toList();
        for (int i = 0; i < slots; i++) {
            var stored = i < captured.size() ? captured.get(i) : ItemStack.EMPTY;
            require(ItemStack.matches(stored, menu.getSlot(i).getItem()),
                    "component differs from view at step " + step + " slot " + i);
        }
    }

    private void sequence() {
        var menu = load(alice, hand);
        var box = alice.getItemInHand(hand);
        for (int i = 0; i < 3; i++) alice.getInventory().setItem(9 + i, newCargo(31 + 12 * i));
        var random = new java.util.Random(2612);
        int picked = 0, reopens = 0;
        for (int step = 1; step <= 512; step++) {
            var occupied = new ArrayList<Integer>();
            for (int i = 0; i < menu.slots.size(); i++)
                if (menu.getSlot(i).getItem().is(template.getItem())) occupied.add(i);
            if (step % 31 == 0) {
                alice.closeContainer();
                balance("sequence close " + step);
                menu = alice.open(hand);
                reopens++;
            } else if (!menu.getCarried().isEmpty()) {
                int dst = random.nextInt(menu.slots.size());
                switch (random.nextInt(6)) {
                    case 0 -> menu.clicked(-999, 1, PICKUP, alice);
                    case 1 -> menu.clicked(dst, 0, PICKUP_ALL, alice);
                    default -> menu.clicked(dst, random.nextInt(2), PICKUP, alice);
                }
            } else {
                require(!occupied.isEmpty(), "all visible goods disappeared");
                int index = occupied.get(random.nextInt(occupied.size()));
                switch (random.nextInt(7)) {
                    case 0, 1 -> menu.clicked(index, 0, QUICK_MOVE, alice);
                    case 2 -> menu.clicked(index, 1 + random.nextInt(8), SWAP, alice);
                    case 3 -> menu.clicked(index, 40, SWAP, alice);
                    case 4 -> menu.clicked(index, random.nextInt(2), THROW, alice);
                    default -> menu.clicked(index, random.nextInt(2), PICKUP, alice);
                }
            }
            require(menu.stillValid(alice), "lost held box during sequence");
            matchView(box, menu, size, step);
            balance("mixed step " + step);
            for (var item : drops()) {
                alice.pickUp(item);
                picked++;
                balance("mixed pickup " + step);
            }
        }
        alice.closeContainer();
        balance("mixed sequence complete");
        require(picked > 0 && reopens == 16 && drops().isEmpty(), "weak sequence coverage");
        System.out.println("IC2_CARGO_MIX seed=2612 actions=512 reopens=" + reopens + " pickups=" + picked);
    }

    private void scenario(String id) {
        require(drops().isEmpty(), "fixture not empty");
        try {
            switch (id) {
                case "cursor_return" -> closeWithCursor(9);
                case "cursor_partial" -> closeWithCursor(2);
                case "cursor_full" -> closeWithCursor(0);
                case "handoff" -> transfer();
                case "late_close" -> handoffBeforeClose(false);
                case "disconnect" -> handoffBeforeClose(true);
                case "mix" -> sequence();
                case "equal_swap" -> identicalInHands();
                case "drag_throw" -> dragAndThrow();
                case "old_tail" -> legacyTail(false);
                case "full_tail" -> legacyTail(true);
                default -> throw new IllegalArgumentException(id);
            }
            System.out.println("IC2_CARGO_CASE " + BuiltInRegistries.ITEM.getKey(container) + " " + hand + " "
                    + id + " checks=" + balances + " boxes=" + expectedBoxes + " named=" + expectedCargo);
        } catch (RuntimeException | AssertionError e) {
            throw new AssertionError("Cargo scenario " + container + " " + hand + " " + id + " " + e, e);
        } finally {
            drops().forEach(Entity::discard);
        }
    }

    private static void verify(ServerLevel world) {
        int count = 0, checks = 0;
        for (boolean shielded : new boolean[]{false, true}) {
            for (var hand : InteractionHand.values()) {
                for (var name : List.of("cursor_return", "cursor_partial", "cursor_full", "handoff",
                        "equal_swap", "drag_throw", "old_tail", "full_tail", "late_close", "disconnect", "mix")) {
                    var fixture = new CargoIntegrityProbe(world, shielded, hand);
                    fixture.scenario(name);
                    checks += fixture.balances;
                    count++;
                }
            }
        }
        for (var hand : InteractionHand.values()) AnalyzerIntegrity.verify(world, hand);
        System.out.println("IC2_CARGO_BALANCE_PASS cases=" + count + " checkpoints=" + checks);
    }

    static void register() {
        CommandRegistrationEvent.EVENT.register((dispatcher, build, selection) ->
                dispatcher.register(Commands.literal("ic2_supplement_cargo").executes(context -> {
                    try {
                        verify(context.getSource().getLevel());
                    } catch (RuntimeException | AssertionError e) {
                        e.printStackTrace();
                        context.getSource().sendFailure(Component.literal("IC2_CARGO_FAIL " + e));
                        return 0;
                    }
                    context.getSource().sendSuccess(() -> Component.literal("IC2_CARGO_PASS"), false);
                    return 1;
                })));
    }
}
