package ic2.port.crops;

import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

final class FarmMenu extends AbstractContainerMenu {
    static RegistrySupplier<MenuType<FarmMenu>> type;
    final FarmLayout layout;
    private final Container inventory;
    private final int[] data = new int[3];

    static void register() {
        var menus = DeferredRegister.create("ic2", Registries.MENU);
        type = menus.register("crop_machine", () -> MenuRegistry.ofExtended(
                (id, player, matron) -> new FarmMenu(id, player, matron, null), ByteBufCodecs.BOOL));
        menus.register();
    }

    FarmMenu(int id, Inventory player, boolean matron, FarmMachineEntity owner) {
        super(type.get(), id);
        layout = matron ? FarmLayout.MATRON : FarmLayout.HARVESTER;
        inventory = owner == null ? new SimpleContainer(layout.cells.size()) : owner;
        inventory.startOpen(player.player);
        addStandardInventorySlots(player, 8, layout.height - 82);
        for (var cell : layout.cells) {
            addSlot(new Slot(inventory, cell.slot(), cell.x(), cell.y(), Slot.Section.CONTAINER) {
                @Override public int getMaxStackSize() { return 64; }
                @Override public boolean mayPlace(ItemStack stack) {
                    return owner == null ? FarmMachineEntity.accepts(layout, cell.slot(), stack, water(), herbicide())
                            : owner.canPlaceItem(cell.slot(), stack);
                }
            });
        }
        addDataSlots(new ContainerData() {
            @Override public int getCount() { return data.length; }
            @Override public int get(int index) { return owner == null ? data[index] : owner.reading(index); }
            @Override public void set(int index, int value) { data[index] = value; }
        });
    }

    int energy() { return data[0]; }
    int water() { return data[1]; }
    int herbicide() { return data[2]; }
    @Override public boolean stillValid(Player player) { return inventory.stillValid(player); }
    @Override public void removed(Player player) { super.removed(player); inventory.stopOpen(player); }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size() || player.containerMenu != this || player.isSpectator()
                || !player.isAlive() || !stillValid(player)) return ItemStack.EMPTY;
        var source = slots.get(index);
        if (!source.hasItem() || !source.mayPickup(player)) return ItemStack.EMPTY;
        var original = source.getItem().copy();
        var remaining = original.copy();
        if (index < 36) {
            // Empty tanks accept unrelated containers for manual placement. A shift-click
            // must still route the measured contents to just the matching intake.
            String fluid = layout == FarmLayout.MATRON ? FarmMachineEntity.contents(original) : "";
            if (fluid.equals(CropCell.WATER)) slots.get(46).safeInsert(remaining);
            else if (fluid.equals(CropCell.WEED_EX)) slots.get(44).safeInsert(remaining);
            else {
                slots.get(36).safeInsert(remaining);
                for (int i = slots.size() - 4; i < slots.size() && !remaining.isEmpty(); i++)
                    slots.get(i).safeInsert(remaining);
                for (int i = 37; i < slots.size() - 4 && !remaining.isEmpty(); i++)
                    slots.get(i).safeInsert(remaining);
            }
        } else moveItemStackTo(remaining, 0, 36, true);
        int moved = original.getCount() - remaining.getCount();
        if (moved <= 0) return ItemStack.EMPTY;
        source.setByPlayer(remaining.isEmpty() ? ItemStack.EMPTY : remaining, original);
        source.onTake(player, original.copyWithCount(moved));
        return original;
    }
}
