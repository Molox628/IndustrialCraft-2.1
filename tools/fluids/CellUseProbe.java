package ic2test.cells;

import com.mojang.authlib.GameProfile;
import dev.architectury.event.events.common.InteractionEvent;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.storage.TagValueInput;

import static ic2test.cells.Probe.BARREL;
import static net.minecraft.core.Direction.WEST;
import static net.minecraft.world.InteractionHand.*;

/** Real interaction events and a real loader tank. Failed operations must preserve both inventories. */
final class CellUseProbe extends Player {
    private static final Component LABEL = Component.literal("Hand exchange");
    private final Probe source;
    private int permissions = Integer.MAX_VALUE;
    private GameType mode = GameType.SURVIVAL;

    private CellUseProbe(ServerLevel level, Probe source) {
        super(level, new GameProfile(UUID.randomUUID(), "NativeUser"));
        this.source = source;
        setPos(8.5, 210, 9.5);
        setYRot(-90);
        setYHeadRot(-90);
    }

    @Override public GameType gameMode() { return mode; }
    @Override public boolean mayUseItemAt(BlockPos pos, Direction side, ItemStack stack) {
        return permissions-- > 0 && super.mayUseItemAt(pos, side, stack);
    }

    private static ItemStack cell(String type, int count) {
        var key = Identifier.fromNamespaceAndPath("ic2", type + "_cell");
        var stack = new ItemStack(BuiltInRegistries.ITEM.getOptional(key).orElseThrow(), count);
        stack.set(DataComponents.CUSTOM_NAME, LABEL);
        return stack;
    }

    private static ItemStack partialWater(int amount) {
        var result = cell("partial_water",1);
        net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA,result,
                tag -> tag.putInt("ic2CropMb",amount));
        return result;
    }

    private List<ItemStack> inventory() {
        return IntStream.range(0, getInventory().getContainerSize()).mapToObj(i -> getInventory().getItem(i).copy()).toList();
    }

    private void reject(String reason, InteractionHand hand, Direction face) {
        long before = source.storedMb();
        var slots = inventory();
        if (InteractionEvent.RIGHT_CLICK_BLOCK.invoker().click(this, hand, BARREL, face).isTrue()
                || source.storedMb() != before || IntStream.range(0, slots.size())
                .anyMatch(i -> !ItemStack.matches(slots.get(i), getInventory().getItem(i))))
            throw new AssertionError("Native cell modified inventory or tank on " + reason + ", mB=" + source.storedMb());
    }

    private void use(InteractionHand hand, ItemStack expected, long remaining) {
        if (!InteractionEvent.RIGHT_CLICK_BLOCK.invoker().click(this, hand, BARREL, WEST).isTrue()
                || !ItemStack.matches(getItemInHand(hand), expected) || source.storedMb() != remaining)
            throw new AssertionError("Native cell exchange " + hand + " result=" + getItemInHand(hand)
                    + " mB=" + source.storedMb() + " expected=" + expected + "/" + remaining);
    }

    static void verify(ServerLevel level, Probe source) {
        if (!level.isEmptyBlock(BARREL)) throw new AssertionError("External tank site occupied");
        level.setBlockAndUpdate(BARREL, Blocks.BARREL.defaultBlockState());
        try {
            var p = new CellUseProbe(level, source);
            p.setItemInHand(MAIN_HAND, cell("fluid", 1));
            p.reject("closed face", MAIN_HAND, Direction.EAST);
            p.mode = GameType.SPECTATOR;
            p.reject("spectator", MAIN_HAND, WEST);
            p.mode = GameType.SURVIVAL;
            p.setPos(1.5, 210, 9.5);
            p.reject("out of reach", MAIN_HAND, WEST);
            p.setPos(8.5, 210, 9.5);

            var barrel = (BaseContainerBlockEntity)level.getBlockEntity(BARREL);
            var data = barrel.saveCustomOnly(level.registryAccess());
            var lock = new CompoundTag();
            lock.putString("items", "minecraft:diamond");
            data.put("lock", lock);
            barrel.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), data));
            if (!barrel.isLocked()) throw new AssertionError("Could not lock test barrel");
            p.reject("locked barrel", MAIN_HAND, WEST);
            data.remove("lock");
            barrel.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), data));

            p.permissions = 1;
            p.reject("permission revoked after extraction", MAIN_HAND, WEST);
            if (p.permissions >= 0) throw new AssertionError("Did not recheck use permissions");
            p.permissions = Integer.MAX_VALUE;
            p.setItemInHand(MAIN_HAND, cell("lava", 1));
            p.reject("wrong type", MAIN_HAND, WEST);
            p.setItemInHand(MAIN_HAND, cell("water", 1));


            var full = new CellUseProbe(level, source);
            for (int i = 0; i < 36; i++) full.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
            full.setItemInHand(OFF_HAND, cell("fluid", 2));
            full.reject("full inventory", OFF_HAND, WEST);

            p.setItemInHand(OFF_HAND, cell("fluid", 1));
            p.use(OFF_HAND, cell("water", 1), 377);
            p.reject("repeated click", OFF_HAND, WEST);
            if (!ItemStack.matches(p.getItemInHand(MAIN_HAND), cell("water", 1)))
                throw new AssertionError("Changed the other hand");

            var q = new CellUseProbe(level, source);
            q.setItemInHand(MAIN_HAND, cell("fluid", 1));
            // A smaller amount is represented by a dedicated partial cell, never a whole bucket.
            q.use(MAIN_HAND,partialWater(377),0);
            q.reject("duplicate partial withdrawal", MAIN_HAND, WEST);
            var r = new CellUseProbe(level, source);
            r.setItemInHand(MAIN_HAND,q.getItemInHand(MAIN_HAND).copy());
            q.setItemInHand(MAIN_HAND, ItemStack.EMPTY);
            r.setShiftKeyDown(true);
            r.use(MAIN_HAND,cell("fluid",1),377);
            // Drain 2 cells into 1623 mB of free space. Fabric retains 13 fractional droplets.
            var s = new CellUseProbe(level, source);
            s.setItemInHand(MAIN_HAND,cell("water",2));
            if (!InteractionEvent.RIGHT_CLICK_BLOCK.invoker().click(s,MAIN_HAND,BARREL,WEST).isTrue())
                throw new AssertionError("Partial stack rejected");
            long stored=source.storedMb();
            int remainder=(int)(2377-stored);
            if (stored < 1999 || stored > 2000 || !ItemStack.matches(s.getItemInHand(MAIN_HAND),partialWater(remainder))
                    || !s.getInventory().contains(cell("fluid",1)))
                throw new AssertionError("Split transfer "+stored+" "+s.getItemInHand(MAIN_HAND));
            s.reject("duplicate return",MAIN_HAND,WEST);
            var t = new CellUseProbe(level,source);
            t.setItemInHand(MAIN_HAND,cell("fluid",1));
            t.use(MAIN_HAND,cell("water",1),stored-1000);
            var u = new CellUseProbe(level,source);
            u.setItemInHand(MAIN_HAND,s.getItemInHand(MAIN_HAND).copy());
            s.setItemInHand(MAIN_HAND, ItemStack.EMPTY);
            u.setShiftKeyDown(true);
            u.use(MAIN_HAND,cell("fluid",1),1377);
        } finally {
            level.setBlockAndUpdate(BARREL, Blocks.AIR.defaultBlockState());
        }
    }
}
