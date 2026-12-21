package ic2.port.handheld;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/** Server authority for held inventories. The opening stack never leaves its original hand.
 * The client mirrors slot restrictions but does not write the item component. */
public abstract class HeldMenu extends AbstractContainerMenu {
    protected final Player owner;
    protected final ItemStack tool;
    protected final SimpleContainer cargo;
    final InteractionHand hand;
    final int locked;
    private final int playerStart;

    protected HeldMenu(MenuType<?> type, int id, Inventory player, int locked, ItemStack tool, int size) {
        super(type, id);
        this.owner = player.player;
        this.tool = tool;
        this.locked = locked;
        this.hand = locked == 40 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        playerStart = size;
        if (size == 0) {
            cargo = null;
            return;
        }
        var contents = tool == null ? ItemContainerContents.EMPTY
                : tool.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
        // Preserve any trailing items from old chest-shaped menus when rewriting the component.
        cargo = new SimpleContainer(Math.max(size, contents.size())) {
            @Override public int getMaxStackSize() { return 64; }
            @Override public void setChanged() {
                super.setChanged();
                if (tool == null || !HeldMenu.this.authorized(owner)) return;
                tool.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(getItems()));
                player.setChanged();
            }
        };
        contents.copyInto(cargo.getItems());
    }

    protected static boolean nested(ItemStack stack) {
        return stack.has(DataComponents.CONTAINER) || stack.has(DataComponents.BUNDLE_CONTENTS);
    }
    final boolean locked(Slot slot) {
        return slot.container == owner.getInventory() && slot.getContainerSlot() == locked;
    }
    @Override protected Slot addSlot(Slot slot) {
        if (!locked(slot)) return super.addSlot(slot);
        return super.addSlot(new Slot(slot.container, locked, slot.x, slot.y, slot.getSection()) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
            @Override public boolean mayPickup(Player player) { return false; }
        });
    }

    @Override public boolean stillValid(Player player) {
        return owner == player && player.isAlive() && !player.isSpectator()
                && (tool == null || tool.getCount() == 1 && player.getItemInHand(hand) == tool
                        && player.getInventory().getItem(locked) == tool);
    }
    protected final boolean authorized(Player player) { return player.containerMenu == this && stillValid(player); }

    @Override public boolean canDragTo(Slot slot) { return !locked(slot) && super.canDragTo(slot); }
    @Override public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return !locked(slot) && super.canTakeItemForPickAll(stack, slot);
    }
    @Override public void clicked(int index, int button, ContainerInput action, Player player) {
        if (!authorized(player) || index >= slots.size()
                || index >= 0 && locked(slots.get(index)) || action == ContainerInput.SWAP && button == locked) return;
        super.clicked(index, button, action, player);
    }
    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!authorized(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        var source = slots.get(index);
        if (!source.hasItem() || !source.mayPickup(player)) return ItemStack.EMPTY;
        var original = source.getItem().copy();
        var remaining = original.copy();
        if (index < playerStart) {
            moveItemStackTo(remaining, playerStart, slots.size(), true);
        } else if (playerStart == 0) {
            if (index < 27) moveItemStackTo(remaining, 27, 36, false);
            else moveItemStackTo(remaining, 0, 27, false);
        } else {
            // Fill compatible stacks first. safeInsert always checks the target's item policy.
            for (int pass = 0; pass < 2; pass++)
                for (int i = 0; i < playerStart && !remaining.isEmpty(); i++) {
                    var target = slots.get(i);
                    if (target.hasItem() == (pass == 0)) target.safeInsert(remaining);
                }
        }
        int moved = original.getCount() - remaining.getCount();
        if (moved <= 0) return ItemStack.EMPTY;
        source.setByPlayer(remaining.isEmpty() ? ItemStack.EMPTY : remaining, original);
        source.onTake(player, original.copyWithCount(moved));
        return original;
    }
}
