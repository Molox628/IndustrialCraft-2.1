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
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import static ic2.port.reactor.ReactorLayout.*;

/** Fixed slot identities across all chamber counts and cooling modes, even during a drag. */
public final class ReactorMenu extends AbstractContainerMenu {
    static RegistrySupplier<MenuType<ReactorMenu>> type;
    static final int SHAPE=0, HEAT=1, LIMIT=2, EU=3, HU=4, INPUT=5, OUTPUT=6, WATER=7, HOT_WATER=8;
    private static final int FIELDS=9;
    private final int[] fields = new int[FIELDS];
    private final Container inventory;
    private final ReactorEntity owner;

    static void register() {
        var menus = DeferredRegister.create("ic2", Registries.MENU);
        type = menus.register("reactor", () -> MenuRegistry.ofExtended(
                (id, player, shape) -> new ReactorMenu(id,player,shape,null), ByteBufCodecs.VAR_INT));
        menus.register();
    }

    ReactorMenu(int id, Inventory player, int initialShape, ReactorEntity owner) {
        super(type.get(),id);
        this.owner = owner;
        fields[SHAPE] = initialShape;
        fields[LIMIT] = Reactor.BASE_HEAT;
        inventory = owner == null ? new SimpleContainer(SIZE) : owner;
        inventory.startOpen(player.player);
        for (int slot=0;slot<GRID;slot++) addSlot(new ReactorSlot(inventory,slot));
        addStandardInventorySlots(player,26,161);
        for (int slot=GRID;slot<SIZE;slot++) addSlot(new ReactorSlot(inventory,slot));
        refreshFields();
        addDataSlots(new ContainerData() {
            @Override public int getCount() { return 2 * FIELDS; }
            @Override public int get(int index) {
                return fields[index/2] >>> ((index%2)*16) & 0xffff;
            }
            @Override public void set(int index, int value) {
                int shift = (index%2)*16;
                fields[index/2] = fields[index/2] & ~(0xffff << shift) | (value & 0xffff) << shift;
            }
        });
    }

    private void refreshFields() {
        if (owner != null)
            for (int i=0; i<FIELDS; i++) fields[i] = owner.menuValue(i);
    }

    @Override public void broadcastChanges() {
        refreshFields();
        super.broadcastChanges();
    }

    int value(int field) { return fields[field]; }
    int columns() { return ReactorLayout.columns(fields[SHAPE]); }
    Slot reactorSlot(int index) { return getSlot(index<GRID ? index : index+36); }
    public boolean fluid() { return ReactorLayout.fluid(fields[SHAPE]); }

    @Override public boolean stillValid(Player player) {
        return inventory.stillValid(player);
    }

    @Override public void removed(Player player) {
        super.removed(player);
        inventory.stopOpen(player);
    }

    private final class ReactorSlot extends Slot {
        ReactorSlot(Container container, int index) {
            super(container,index,ReactorLayout.x(index),ReactorLayout.y(index),Slot.Section.CONTAINER);
        }

        @Override public boolean isActive() {
            int slot = getContainerSlot();
            return active(fields[SHAPE],slot);
        }

        @Override public boolean mayPlace(ItemStack stack) {
            if (owner!=null) return owner.canPlaceItem(getContainerSlot(),stack);
            String outlet = fields[OUTPUT] == 0 ? "" :
                    fields[HOT_WATER] != 0 ? CoolantCircuit.HOT_WATER : CoolantCircuit.HOT;
            return ReactorEntity.accepts(fields[SHAPE],getContainerSlot(),stack,outlet);
        }

        @Override public boolean mayPickup(Player player) {
            return isActive() && !player.isSpectator() && super.mayPickup(player);
        }

        @Override public int getMaxStackSize() {
            return getContainerSlot() < GRID ? 1 : Math.min(64,super.getMaxStackSize());
        }
    }

    @Override public boolean canDragTo(Slot slot) {
        return slot.isActive() && super.canDragTo(slot);
    }
    @Override public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.isActive() && super.canTakeItemForPickAll(stack,slot);
    }

    @Override public void clicked(int index, int button, ContainerInput action, Player player) {
        if (player.containerMenu != this || player.isSpectator() || !stillValid(player)) return;
        // Inventory packets can arrive between the removal of a chamber and the next broadcast.
        if (owner != null) fields[SHAPE] = owner.currentShape();
        if (index >= slots.size() || index >= 0 && !slots.get(index).isActive()) {
            if (owner != null) sendAllDataToRemote();
            return;
        }
        super.clicked(index,button,action,player);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size() || player.containerMenu != this
                || player.isSpectator() || !stillValid(player)) return ItemStack.EMPTY;
        if (owner != null) fields[SHAPE] = owner.currentShape();
        Slot source = slots.get(index);
        if (!source.isActive() || !source.hasItem() || !source.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack saved = source.getItem().copy(), left = saved.copy();
        if (index < GRID || index >= GRID+36) {
            moveItemStackTo(left,GRID,GRID+36,true);
        } else {
            // A generic partial-stack merge may bypass mayPlace; use Slot.safeInsert for every cell.
            for (int i=0; i<EMPTY_OUTPUT && !left.isEmpty(); i++) {
                Slot target = reactorSlot(i);
                if (target.isActive()) target.safeInsert(left);
            }
        }
        int moved = saved.getCount()-left.getCount();
        if (moved <= 0) return ItemStack.EMPTY;
        source.setByPlayer(left.isEmpty() ? ItemStack.EMPTY : left, saved);
        source.onTake(player, saved.copyWithCount(moved));
        return saved;
    }
}
