package ic2.port.mining;

import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import ic2.port.mining.Mining.Machine;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.material.Fluids;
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

/** Retain the original menu slot order while keeping the port's persisted inventory indices. */
final class MiningMenu extends AbstractContainerMenu {
    static RegistrySupplier<MenuType<MiningMenu>> type;
    final MiningLayout layout;
    private final Container inventory;
    private final int[] data = new int[16];
    private final int playerStart, machineStart;

    static void register() {
        var menus = DeferredRegister.create("ic2", Registries.MENU);
        type = menus.register("mining", () -> MenuRegistry.ofExtended(
                (id, player, code) -> new MiningMenu(id, player, Machine.values()[code], null), ByteBufCodecs.VAR_INT));
        menus.register();
    }

    MiningMenu(int id, Inventory player, Machine kind, MiningEntity owner) {
        super(type.get(), id);
        layout = MiningLayout.of(kind);
        inventory = owner == null ? new SimpleContainer(9 * kind.rows) : owner;
        inventory.startOpen(player.player);
        playerStart = layout.playerFirst() ? 0 : layout.cells().size();
        machineStart = layout.playerFirst() ? 36 : 0;
        if (layout.playerFirst()) addStandardInventorySlots(player, 8, layout.inventoryY());
        for (var cell : layout.cells()) {
            addSlot(new Slot(inventory, cell.slot(), cell.x(), cell.y(), Slot.Section.CONTAINER) {
                @Override public int getMaxStackSize() { return 64; }
                @Override public boolean mayPlace(ItemStack stack) {
                    return owner == null ? !disabled() && MiningEntity.accepts(kind, cell.slot(), stack, data[14])
                            : owner.canPlaceItem(cell.slot(), stack);
                }
            });
        }
        if (!layout.playerFirst()) addStandardInventorySlots(player, 8, layout.inventoryY());
        addDataSlots(new ContainerData() {
            @Override public int getCount() { return data.length; }
            @Override public int get(int index) { return owner == null ? data[index] : owner.reading(index); }
            @Override public void set(int index, int value) { data[index] = value; }
        });
    }

    int energy() { return data[0] & 0xffff | data[1] << 16; }
    int capacity() { return data[2] & 0xffff | data[3] << 16; }
    int progress() { return data[4]; }
    int ticks() { return data[5]; }
    String fluid() {
        if (amount() == 0) return "";
        var type = BuiltInRegistries.FLUID.byId(data[6] & 0xffff | data[15] << 16);
        return type == null || type == Fluids.EMPTY ? "" : BuiltInRegistries.FLUID.getKey(type).toString();
    }
    int amount() { return data[7]; }
    int mode() { return data[8]; }
    boolean active() { return data[9] != 0; }
    int x() { return (short)data[10]; }
    int y() { return (short)data[11]; }
    int z() { return (short)data[12]; }
    boolean disabled() { return data[13] != 0; }

    @Override public boolean stillValid(Player player) { return inventory.stillValid(player); }
    @Override public void removed(Player player) { super.removed(player); inventory.stopOpen(player); }

    private boolean authorized(Player player) {
        return player.containerMenu == this && player.isAlive() && !player.isSpectator() && stillValid(player);
    }
    @Override public boolean clickMenuButton(Player player, int button) {
        if (!authorized(player) || !(inventory instanceof MiningEntity owner)
                || !player.level().mayInteract(player, owner.getBlockPos()) || !owner.button(button)) return false;
        broadcastChanges();
        return true;
    }
    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!authorized(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        var source = slots.get(index);
        if (!source.hasItem() || !source.mayPickup(player)) return ItemStack.EMPTY;
        var original = source.getItem().copy();
        var remaining = original.copy();
        if (index >= playerStart && index < playerStart + 36) {
            // Prefer a specialized slot to filters or general storage.
            int end = machineStart + layout.cells().size();
            for (int i = machineStart; i < end && !remaining.isEmpty(); i++) {
                var target = slots.get(i);
                if (target.getContainerSlot() >= 9 && remaining.getCount() < original.getCount()) break;
                target.safeInsert(remaining);
            }
        } else moveItemStackTo(remaining, playerStart, playerStart + 36, true);
        int moved = original.getCount() - remaining.getCount();
        if (moved <= 0) return ItemStack.EMPTY;
        source.setByPlayer(remaining.isEmpty() ? ItemStack.EMPTY : remaining, original);
        source.onTake(player, original.copyWithCount(moved));
        return original;
    }
}
