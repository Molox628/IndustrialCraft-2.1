package ic2.port.rotors;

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

/** A single gearbox slot. Inventory and telemetry travel through the normal menu channel. */
final class RotorMenu extends AbstractContainerMenu {
    static RegistrySupplier<MenuType<RotorMenu>> type;
    static final int ROTOR = 36;
    final boolean water;
    private final Player user;
    private final Container inventory;
    private final int[] readings = new int[5];

    static void register() {
        var menus = DeferredRegister.create("ic2", Registries.MENU);
        type = menus.register("rotor_gearbox", () -> MenuRegistry.ofExtended(
                (id, player, water) -> new RotorMenu(id, player, water, null), ByteBufCodecs.BOOL));
        menus.register();
    }

    RotorMenu(int id, Inventory player, boolean water, RotorEntity owner) {
        super(type.get(), id);
        this.water = water;
        user = player.player;
        inventory = owner == null ? new SimpleContainer(1) : owner;
        inventory.startOpen(player.player);
        addStandardInventorySlots(player, 8, 84);
        addSlot(new Slot(inventory, 0, 80, 26, Slot.Section.CONTAINER) {
            @Override public boolean mayPlace(ItemStack stack) {
                return RotorEntity.accepted(stack, water) != null;
            }
            @Override public int getMaxStackSize() { return 64; }
        });
        addDataSlots(new ContainerData() {
            @Override public int getCount() { return readings.length; }
            @Override public int get(int index) {
                if (owner == null) return readings[index];
                return switch (index) {
                    case 0 -> owner.condition().ordinal();
                    case 1 -> owner.output() & 0xffff;
                    case 2 -> owner.output() >>> 16;
                    case 3 -> (int) owner.strength();
                    case 4 -> owner.river() ? 1 : 0;
                    default -> throw new IndexOutOfBoundsException(index);
                };
            }
            @Override public void set(int index, int value) { readings[index] = value; }
        });
    }
    Rotor.Status condition() { return Rotor.Status.values()[readings[0]]; }
    int output() { return (readings[1] & 0xffff) | (readings[2] << 16); }
    int wind() { return readings[3]; }
    boolean river() { return readings[4] != 0; }
    static String message(Rotor.Status status) {
        return switch (status) {
            case BIOME -> "rotor.ic2.biome";
            case MISSING -> "rotor.ic2.missing";
            case BLOCKED -> "rotor.ic2.blocked";
            case WEAK -> "rotor.ic2.weak";
            case OVERLAP -> "rotor.ic2.overlap";
            case OVERLOADED -> "rotor.ic2.strong";
            case RUNNING -> throw new IllegalArgumentException("Running rotor has no warning");
        };
    }
    @Override public boolean stillValid(Player player) { return player == user && inventory.stillValid(player); }
    @Override public void removed(Player player) {
        super.removed(player);
        inventory.stopOpen(player);
    }

    private boolean authorized(Player player) {
        return player.containerMenu == this && player.isAlive() && !player.isSpectator() && stillValid(player);
    }
    @Override public void clicked(int index, int button, ContainerInput type, Player player) {
        if (!authorized(player) || index >= slots.size() || index < -1 && index != -999) return;
        super.clicked(index, button, type, player);
    }
    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!authorized(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot source = slots.get(index);
        if (!source.hasItem() || !source.mayPickup(player)) return ItemStack.EMPTY;
        var original = source.getItem().copy();
        var rest = original.copy();
        if (index == ROTOR) moveItemStackTo(rest, 0, ROTOR, true);
        else getSlot(ROTOR).safeInsert(rest);
        int moved = original.getCount() - rest.getCount();
        if (moved == 0) return ItemStack.EMPTY;
        source.setByPlayer(rest.isEmpty() ? ItemStack.EMPTY : rest, original);
        source.onTake(player, original.copyWithCount(moved));
        return original;
    }
}
