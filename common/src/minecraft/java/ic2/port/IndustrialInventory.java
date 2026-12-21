package ic2.port;

import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Access policy shared by GUI clicks, shift-clicks and sided automation. */
public abstract class IndustrialInventory extends BaseContainerBlockEntity implements WorldlyContainer {
    private NonNullList<ItemStack> contents;
    private final int size;

    protected IndustrialInventory(BlockEntityType<?> type, BlockPos pos, BlockState state, int rows) {
        super(type, pos, state);
        size = 9 * rows;
        contents = NonNullList.withSize(size, ItemStack.EMPTY);
    }
    protected static String key(ItemStack stack) {
        return stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }
    protected static ItemStack stack(String id, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).orElseThrow(), count);
    }
    protected boolean fits(int slot, ItemStack incoming) {
        var present = getItem(slot);
        return present.isEmpty() || ItemStack.isSameItemSameComponents(present, incoming)
                && present.getCount() + incoming.getCount() <= present.getMaxStackSize();
    }
    protected void add(int slot, ItemStack incoming) {
        if (getItem(slot).isEmpty()) setItem(slot, incoming);
        else getItem(slot).grow(incoming.getCount());
        setChanged();
    }
    @Override protected Component getDefaultName() { return getBlockState().getBlock().getName(); }
    @Override public int getContainerSize() { return size; }
    @Override protected NonNullList<ItemStack> getItems() { return contents; }
    @Override protected void setItems(NonNullList<ItemStack> items) { contents = items; }
    @Override public int[] getSlotsForFace(Direction face) { return IntStream.range(0, size).toArray(); }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction face) {
        return canPlaceItem(slot, stack);
    }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction face) {
        return slot == 1 && face == Direction.DOWN;
    }
    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        ContainerHelper.saveAllItems(out, contents);
    }
    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        contents = NonNullList.withSize(size, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(in, contents);
    }
    protected int limit(int slot) { return 64; }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory player) {
        var type = switch (size/9) {
            case 1 -> MenuType.GENERIC_9x1;
            case 2 -> MenuType.GENERIC_9x2;
            case 3 -> MenuType.GENERIC_9x3;
            case 4 -> MenuType.GENERIC_9x4;
            case 5 -> MenuType.GENERIC_9x5;
            case 6 -> MenuType.GENERIC_9x6;
            default -> throw new IllegalStateException("Unsupported inventory size");
        };
        return new ChestMenu(type, id, player, this, size/9) {
            @Override protected Slot addSlot(Slot slot) {
                if (slot.container != IndustrialInventory.this) return super.addSlot(slot);
                return super.addSlot(new Slot(slot.container, slot.getContainerSlot(), slot.x, slot.y, slot.getSection()) {
                    @Override public boolean mayPlace(ItemStack stack) {
                        return container.canPlaceItem(getContainerSlot(), stack);
                    }
                    @Override public int getMaxStackSize() { return limit(getContainerSlot()); }
                });
            }
        };
    }
}
