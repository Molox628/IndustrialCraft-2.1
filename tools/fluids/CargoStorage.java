package ic2test.cells;

import dev.architectury.event.events.common.CommandRegistrationEvent;
import java.lang.ref.WeakReference;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import static ic2test.cells.CargoIntegrityProbe.*;
import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static net.minecraft.world.inventory.ContainerInput.*;

/** Change contents of an ordinary barrel exclusively via the vanilla menu. No participant
 * nor any stack or open menu is kept alive between chunk unload and reload. */
final class CargoStorage {
    private static final BlockPos SITE = new BlockPos(3204, 160, 3204);
    private static final int[] COUNTS = {17, 23, 31, 43};
    private static WeakReference<BlockEntity> previous = new WeakReference<>(null);

    private static Actor player(ServerLevel world) {
        var actor = new Actor(world, "CargoArchive");
        actor.setPos(3204.5, 161.1, 3204.5);
        return actor;
    }

    private static ItemStack cargo(int id, int count) {
        var stack = new ItemStack(item(id % 2 == 0 ? "insulated_copper_cable" : "tiny_plutonium"), count);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Lot " + id));
        return stack;
    }

    private static ItemStack box(int id) {
        var stack = new ItemStack(item(id % 2 == 0 ? "tool_box" : "containment_box"));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Box " + id));
        return stack;
    }

    private static AbstractContainerMenu open(Actor actor) {
        var entity = actor.level().getBlockEntity(SITE);
        require(entity instanceof MenuProvider && entity instanceof Container, "missing barrel");
        require(actor.openMenu((MenuProvider)entity).isPresent(), "barrel refused access");
        var menu = actor.containerMenu;
        require(menu.slots.size() == 63 && menu.stillValid(actor), "wrong barrel menu");
        return menu;
    }

    private static void move(Actor actor, AbstractContainerMenu menu, int from, int to) {
        var original = menu.getSlot(from).getItem().copy();
        require(!original.isEmpty() && !menu.getSlot(to).hasItem() && menu.getCarried().isEmpty(), "transfer setup");
        menu.clicked(from, 0, PICKUP, actor);
        menu.clicked(to, 0, PICKUP, actor);
        require(!menu.getSlot(from).hasItem() && menu.getCarried().isEmpty()
                && ItemStack.matches(original, menu.getSlot(to).getItem()), "barrel transfer failed");
    }

    private static void populate(ServerLevel world) {
        require(world.isEmptyBlock(SITE), "occupied archive site");
        require(world.setBlockAndUpdate(SITE, Blocks.BARREL.defaultBlockState()), "barrel placement");
        var actor = player(world);
        for (int i = 0; i < COUNTS.length; i++) {
            actor.getInventory().setSelectedSlot(i);
            actor.setItemInHand(MAIN_HAND, box(i));
            actor.getInventory().setItem(9, cargo(i, COUNTS[i]));
            var local = actor.open(MAIN_HAND);
            local.clicked(local.findSlot(actor.getInventory(), 9).orElseThrow(), 0, QUICK_MOVE, actor);
            require(ItemStack.matches(local.getSlot(0).getItem(), cargo(i, COUNTS[i])), "initial item insertion");
            actor.closeContainer();
        }
        var menu = open(actor);
        for (int i = 0; i < COUNTS.length; i++)
            move(actor, menu, menu.findSlot(actor.getInventory(), i).orElseThrow(), i);
        actor.closeContainer();
        require(actor.getInventory().isEmpty(), "sender kept an extra copy");
    }

    private static void withdraw(ServerLevel world) {
        // First two boxes are emptied and stored elsewhere, the third is half-emptied,
        // and the fourth remains untouched as a control.
        for (int i = 0; i < 3; i++) {
            var actor = player(world);
            var menu = open(actor);
            menu.clicked(i, 0, PICKUP, actor);
            actor.closeContainer();
            require(actor.getMainHandItem().is(box(i).getItem()), "close with filled container on cursor");
            var local = actor.open(MAIN_HAND);
            local.clicked(0, i == 2 ? 1 : 0, PICKUP, actor);
            actor.closeContainer();
            int amount = i == 2 ? 16 : COUNTS[i];
            var goods = actor.getInventory().getItem(1);
            require(ItemStack.matches(goods, cargo(i, amount)), "cursor not returned to reader");
            menu = open(actor);
            move(actor, menu, menu.findSlot(actor.getInventory(), 0).orElseThrow(), i == 2 ? i : 18 + i);
            move(actor, menu, menu.findSlot(actor.getInventory(), 1).orElseThrow(), 9 + i);
            actor.closeContainer();
            require(actor.getInventory().isEmpty(), "items retained by reader");
        }
    }

    private static void inspect(ServerLevel level, boolean changed) {
        var entity = level.getBlockEntity(SITE);
        require(entity instanceof Container, "unavailable archive");
        var barrel = (Container)entity;
        int boxes = 0, loose = 0, nested = 0;
        for (int i = 0; i < barrel.getContainerSize(); i++) {
            var actual = barrel.getItem(i);
            if (changed && i >= 9 && i <= 11) {
                int n = i == 11 ? 16 : COUNTS[i - 9];
                require(ItemStack.matches(actual, cargo(i - 9, n)), "wrong loose stack " + i);
                loose += n;
            } else if (i < 4 && (!changed || i >= 2) || changed && (i == 18 || i == 19)) {
                int id = i < 4 ? i : i - 18;
                int n = changed && id < 2 ? 0 : changed && id == 2 ? 15 : COUNTS[id];
                require(actual.getCount() == 1 && actual.is(box(id).getItem())
                        && box(id).get(DataComponents.CUSTOM_NAME).equals(actual.get(DataComponents.CUSTOM_NAME)),
                        "missing or misidentified box " + i);
                var children = actual.get(DataComponents.CONTAINER).nonEmptyItemCopyStream().toList();
                require(n == 0 ? children.isEmpty() : children.size() == 1
                        && ItemStack.matches(children.getFirst(), cargo(id, n)), "stale nested stack " + i);
                boxes++;
                nested += n;
            } else require(actual.isEmpty(), "extra stack in " + i);
        }
        require(boxes == 4 && loose + nested == 114, "archive count");
        previous = new WeakReference<>(entity);
        System.out.println("IC2_CARGO_STORAGE_COUNT boxes=" + boxes + " loose=" + loose + " nested=" + nested);
    }

    private static void run(ServerLevel world, int step) {
        var chunk = world.getChunkSource().getChunkNow(SITE.getX() >> 4, SITE.getZ() >> 4);
        if (step == 1 || step == 3) {
            require(chunk == null, "archive chunk still loaded");
            var old = previous.get();
            require(old == null || old.isRemoved(), "old barrel not removed");
            return;
        }
        require(chunk != null, "missing archive chunk");
        if (step == 0) {
            populate(world);
            inspect(world, false);
        } else {
            require(world.getBlockEntity(SITE) != previous.get(), "reused the previous block entity");
            if (step == 2) {
                inspect(world, false);
                withdraw(world);
                inspect(world, true);
            } else inspect(world, true);
        }
    }

    static void register() {
        CommandRegistrationEvent.EVENT.register((dispatcher, build, selection) -> {
            for (int n = 0; n < 5; n++) {
                int step = n;
                dispatcher.register(Commands.literal("ic2_supplement_archive_" + step).executes(context -> {
                    try {
                        run(context.getSource().getLevel(), step);
                    } catch (RuntimeException | AssertionError error) {
                        error.printStackTrace();
                        context.getSource().sendFailure(Component.literal("IC2_CARGO_STORAGE_FAIL " + error));
                        return 0;
                    }
                    context.getSource().sendSuccess(() -> Component.literal("IC2_CARGO_STORAGE_PASS_" + step), false);
                    return 1;
                }));
            }
        });
    }
}
