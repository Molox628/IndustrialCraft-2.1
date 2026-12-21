package ic2.port.reactor;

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
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import static ic2.port.reactor.CoolantInjector.*;

final class InjectorMenu extends AbstractContainerMenu {
    static RegistrySupplier<MenuType<InjectorMenu>> type;
    private final Player owner;
    private final Container inventory;
    private final DataSlot energy;

    static void register() {
        var menus = DeferredRegister.create("ic2", Registries.MENU);
        type = menus.register("reactor_injector", () -> MenuRegistry.ofExtended(
                (id, player, rsh) -> new InjectorMenu(id, player, rsh, null), ByteBufCodecs.BOOL));
        menus.register();
    }

    InjectorMenu(int id, Inventory player, boolean rsh, CoolantInjectorEntity tile) {
        super(type.get(), id);
        owner = player.player;
        inventory = tile == null ? new SimpleContainer(SIZE) : tile;
        inventory.startOpen(owner);
        for (int i = 0; i < DISCHARGE; i++) {
            addSlot(new Slot(inventory, physical(i), x(i), y(i), Slot.Section.CONTAINER) {
                @Override public int getMaxStackSize() { return 64; }
                @Override public boolean mayPlace(ItemStack stack) {
                    return CoolantInjectorEntity.accepts(rsh, getContainerSlot(), stack);
                }
            });
        }
        addStandardInventorySlots(player, 8, 84);
        energy = addDataSlot(new DataSlot() {
            private int value;
            @Override public int get() { return tile == null ? value : CAPACITY - tile.demandedEu(); }
            @Override public void set(int data) { value = Math.min(CAPACITY, data & 65535); }
        });
    }

    int eu() { return energy.get(); }
    @Override public boolean stillValid(Player user) { return owner == user && inventory.stillValid(user); }
    @Override public void removed(Player user) { super.removed(user); inventory.stopOpen(user); }

    private boolean authorized(Player user) {
        return user.containerMenu == this && user.isAlive() && !user.isSpectator() && stillValid(user);
    }

    @Override public void clicked(int index, int button, ContainerInput action, Player user) {
        if (!authorized(user) || index >= slots.size() || index < -1 && index != -999) return;
        super.clicked(index, button, action, user);
    }

    @Override public ItemStack quickMoveStack(Player user, int index) {
        if (!authorized(user) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        var source = slots.get(index);
        if (!source.hasItem() || !source.mayPickup(user)) return ItemStack.EMPTY;
        var original = source.getItem().copy();
        var left = original.copy();
        if (index < DISCHARGE) {
            moveItemStackTo(left, DISCHARGE, slots.size(), true);
        } else {
            for (boolean occupied : new boolean[]{true, false}) {
                for (int i = 0; i < DISCHARGE && !left.isEmpty(); i++) {
                    var target = slots.get(i);
                    if (target.hasItem() == occupied) target.safeInsert(left);
                }
            }
        }
        int moved = original.getCount() - left.getCount();
        if (moved == 0) return ItemStack.EMPTY;
        source.setByPlayer(left.isEmpty() ? ItemStack.EMPTY : left, original);
        source.onTake(user, original.copyWithCount(moved));
        return original;
    }
}
