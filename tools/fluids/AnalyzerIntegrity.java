package ic2test.cells;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import static ic2test.cells.CargoIntegrityProbe.*;
import static net.minecraft.world.InteractionHand.*;
import static net.minecraft.world.inventory.ContainerInput.*;

/** Handoff with pending analysis, a charged battery, repeated refreshes and a result on the cursor. */
final class AnalyzerIntegrity {
    private static final Component LABEL = Component.literal("Plant 174");

    private static ItemStack seed() {
        var stack = new ItemStack(item("crop_seed_bag"));
        stack.set(DataComponents.CUSTOM_NAME, LABEL);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, data -> {
            data.putString("owner", "ic2");
            data.putString("id", "reed");
            data.putByte("growth", (byte)17);
            data.putByte("gain", (byte)8);
            data.putByte("resistance", (byte)31);
            data.putByte("scan", (byte)0);
        });
        return stack;
    }

    private static CompoundTag tag(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    private static void checkSeed(ItemStack seed, int scan) {
        require(seed.is(item("crop_seed_bag")) && seed.getCount() == 1 && LABEL.equals(seed.get(DataComponents.CUSTOM_NAME)),
                "unnamed or duplicated seed");
        var data = tag(seed);
        require(data.getStringOr("id", "").equals("reed") && data.getIntOr("scan", -1) == scan
                && data.getIntOr("growth", -1) == 17 && data.getIntOr("gain", -1) == 8
                && data.getIntOr("resistance", -1) == 31, "seed changed " + data);
    }

    private static int eu(ItemStack item) {
        return tag(item).getIntOr("ic2Charge", 0);
    }

    private static void snapshot(ItemStack analyzer, AbstractContainerMenu menu, int battery, int analyzerEu,
                                 int scan, int slot) {
        var samples = analyzer.get(DataComponents.CONTAINER).itemCopies().toList();
        require(samples.size() == 3 && samples.get(2).is(item("re_battery")) && samples.get(2).getCount() == 1,
                "missing or duplicate battery " + samples);
        require(eu(samples.get(2)) == battery && eu(analyzer) == analyzerEu,
                "battery/analyzer " + eu(samples.get(2)) + "/" + eu(analyzer) + " expected " + battery + "/" + analyzerEu);
        for (int i = 0; i < 3; i++) {
            if (menu != null) require(ItemStack.matches(samples.get(i), menu.getSlot(i).getItem()),
                    "menu and stored samples diverged at " + i);
            if (i == slot) checkSeed(samples.get(i), scan);
            else if (i != 2) require(samples.get(i).isEmpty(), "unexpected input/output " + i);
        }
    }

    private static void tick(Actor owner, AbstractContainerMenu menu) {
        owner.tickCount++;
        for (int i = 0; i < 5; i++) menu.broadcastChanges();
    }

    static void verify(ServerLevel level, InteractionHand hand) {
        var sender = new Actor(level, "ScanAlice");
        var receiver = new Actor(level, "ScanBob");
        var analyzer = new ItemStack(item("cropnalyzer"));
        var battery = new ItemStack(item("re_battery"));
        CustomData.update(DataComponents.CUSTOM_DATA, battery, tag -> tag.putInt("ic2Charge", 400));
        sender.setItemInHand(hand, analyzer);
        sender.getInventory().setItem(9, seed());
        sender.getInventory().setItem(10, battery);
        var start = sender.open(hand);
        start.clicked(3, 0, QUICK_MOVE, sender);
        start.clicked(4, 0, QUICK_MOVE, sender);
        start.broadcastChanges();
        snapshot(analyzer, start, 400, 0, 0, 0);
        sender.closeContainer();
        var old = sender.open(hand);
        old.broadcastChanges();
        snapshot(analyzer, old, 400, 0, 0, 0);
        tick(sender, old);
        snapshot(analyzer, old, 300, 90, 1, 1);
        if (hand == OFF_HAND) sender.swapHands();
        require(level.getEntitiesOfClass(ItemEntity.class, AREA).isEmpty(), "analyzer fixture occupied");
        try {
            sender.drop(true);
            require(!old.stillValid(sender), "analyzer still authorized after drop");
            var drops = level.getEntitiesOfClass(ItemEntity.class, AREA);
            require(drops.size() == 1, "missing dropped analyzer");
            receiver.pickUp(drops.getFirst());
            var moved = receiver.getMainHandItem();
            require(moved.is(item("cropnalyzer")), "unexpected pickup");
            var active = receiver.open(MAIN_HAND);
            tick(sender, old);
            snapshot(moved, active, 300, 90, 1, 1);
            tick(receiver, active);
            // The occupied output blocks another scan, but charging must still occur at most once.
            snapshot(moved, active, 200, 190, 1, 1);
            sender.closeContainer();
            snapshot(moved, active, 200, 190, 1, 1);
            active.clicked(1, 0, PICKUP, receiver);
            checkSeed(active.getCarried(), 1);
            active.clicked(0, 0, PICKUP, receiver);
            active.broadcastChanges();
            snapshot(moved, active, 200, 190, 1, 0);
            tick(receiver, active);
            snapshot(moved, active, 100, 200, 2, 1);
            active.clicked(1, 0, PICKUP, receiver);
            receiver.closeContainer();
            snapshot(moved, null, 100, 200, 2, -1);
            var reopened = receiver.open(MAIN_HAND);
            snapshot(moved, reopened, 100, 200, 2, -1);
            receiver.closeContainer();
            require(receiver.getInventory().countItem(item("crop_seed_bag")) == 1
                    && receiver.getInventory().countItem(item("cropnalyzer")) == 1
                    && sender.getInventory().isEmpty()
                    && level.getEntitiesOfClass(ItemEntity.class, AREA).isEmpty(), "lost or duplicated inventory");
            for (int i = 0; i < 36; i++) {
                var held = receiver.getInventory().getItem(i);
                if (!held.isEmpty() && held != moved) checkSeed(held, 2);
            }
            System.out.println("IC2_CARGO_ANALYZER_PASS " + hand + " battery=100 analyzer=200 cost=10+90 seed=1");
        } finally {
            level.getEntitiesOfClass(ItemEntity.class, AREA).forEach(Entity::discard);
        }
    }
}
