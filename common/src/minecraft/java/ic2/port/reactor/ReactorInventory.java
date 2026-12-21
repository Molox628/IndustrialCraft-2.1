package ic2.port.reactor;

import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

abstract class ReactorInventory extends BaseContainerBlockEntity implements WorldlyContainer {
    private NonNullList<ItemStack> items;
    private final int[] indices;
    private final MenuType<ChestMenu> screen;

    ReactorInventory(BlockEntityType<?> type, BlockPos pos, BlockState state, MenuType<ChestMenu> screen, int rows) {
        this(type, pos, state, rows * 9, screen);
    }

    ReactorInventory(BlockEntityType<?> type, BlockPos pos, BlockState state, int size, MenuType<ChestMenu> screen) {
        super(type, pos, state);
        this.screen = screen;
        this.items = NonNullList.withSize(size, ItemStack.EMPTY);
        this.indices = IntStream.range(0, size).toArray();
    }

    abstract void serverTick();
    abstract Component status();

    final void setActive(boolean active) {
        var state = getBlockState();
        if (state.getValue(LIT) != active) {
            level.setBlock(getBlockPos(), state.setValue(LIT, active), Block.UPDATE_CLIENTS);
        }
    }

    @Override protected Component getDefaultName() { return getBlockState().getBlock().getName(); }
    @Override public int getContainerSize() { return indices.length; }
    @Override protected NonNullList<ItemStack> getItems() { return items; }
    @Override protected void setItems(NonNullList<ItemStack> value) { items = value; }
    @Override public int[] getSlotsForFace(Direction face) { return indices.clone(); }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack item, Direction side) {
        return canPlaceItem(slot, item);
    }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack item, Direction side) { return false; }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        ContainerHelper.saveAllItems(out, items);
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        items = NonNullList.withSize(indices.length, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(in, items);
    }

    @Override protected AbstractContainerMenu createMenu(int id, Inventory player) {
        return new ChestMenu(screen, id, player, this, getContainerSize() / 9) {
            @Override protected Slot addSlot(Slot original) {
                if (original.container != ReactorInventory.this) return super.addSlot(original);
                return super.addSlot(new Slot(original.container, original.getContainerSlot(),
                        original.x, original.y, original.getSection()) {
                    @Override public boolean mayPlace(ItemStack stack) {
                        return container.canPlaceItem(getContainerSlot(), stack);
                    }
                });
            }
        };
    }
}
