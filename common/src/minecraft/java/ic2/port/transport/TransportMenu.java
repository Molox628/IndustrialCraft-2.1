package ic2.port.transport;

import dev.architectury.registry.menu.ExtendedMenuDataProvider;
import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import static ic2.port.transport.TransportLayout.Role;

public final class TransportMenu extends AbstractContainerMenu {
    static RegistrySupplier<MenuType<TransportMenu>> type;
    private static final int FIELDS = 5;
    private final Container tile;
    private final Player owner;
    private final ContainerData data;
    final TransportLayout layout;
    private final int playerStart;

    static void register() {
        var menus = DeferredRegister.create("ic2", Registries.MENU);
        type = menus.register("transport", () -> MenuRegistry.ofExtended((id, inv, name) -> {
            boolean auxiliary = name.startsWith("+");
            var layout = TransportLayout.of(auxiliary ? name.substring(1) : name, auxiliary);
            int size = layout.cells().stream().filter(c -> c.role() != Role.PLAYER)
                    .mapToInt(TransportLayout.Cell::index).max().orElse(-1) + 1;
            return new TransportMenu(id, inv, layout, new SimpleContainer(size), new SimpleContainerData(FIELDS));
        }, ByteBufCodecs.STRING_UTF8));
        menus.register();
    }

    static void open(Player player, TransportEntity tile, boolean auxiliary) {
        if (!(player instanceof ServerPlayer server) || !tile.stillValid(player)
                || auxiliary && !tile.hasSupplement()) return;
        MenuRegistry.openExtendedMenu(server, new ExtendedMenuDataProvider<String>() {
            @Override public String getExtraData(ServerPlayer player) {
                return (auxiliary ? "+" : "") + tile.name;
            }
            @Override public StreamCodec<? super RegistryFriendlyByteBuf, String> getExtraDataCodec() {
                return ByteBufCodecs.STRING_UTF8;
            }
            @Override public Component getDisplayName() {
                return auxiliary ? Component.translatable(tile.name.equals("item_buffer_2")
                        ? "gui.ic2.transport.recovery" : "gui.ic2.transport.cells") : tile.getDisplayName();
            }
            @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player user) {
                if (user != player || !tile.stillValid(user)) return null;
                if (!auxiliary) return tile.createMenu(id,inv,user);
                return tile.canOpen(user) && tile.hasSupplement() ? TransportMenu.server(id,inv,tile,true) : null;
            }
        });
    }

    static TransportMenu server(int id, Inventory inv, TransportEntity tile, boolean auxiliary) {
        return new TransportMenu(id, inv, TransportLayout.of(tile.name,auxiliary),tile,new ContainerData() {
            @Override public int get(int slot) {
                return switch (slot) {
                    case 0 -> tile.fluidAmount() & 65535;
                    case 1 -> tile.fluidAmount() >>> 16;
                    case 2 -> TankItem.code(tile.fluidId()) & 65535;
                    case 4 -> TankItem.code(tile.fluidId()) >>> 16;
                    case 3 -> tile.hasSupplement() ? 1 : 0;
                    default -> throw new IndexOutOfBoundsException(slot);
                };
            }
            @Override public void set(int slot, int value) {}
            @Override public int getCount() { return FIELDS; }
        });
    }

    private TransportMenu(int id, Inventory inv, TransportLayout layout, Container tile, ContainerData data) {
        super(type.get(), id);
        this.tile = tile;
        owner = inv.player;
        this.layout = layout;
        this.data = data;
        tile.startOpen(inv.player);
        int start = -1;
        for (var c : layout.cells()) {
            if (c.role() == Role.PLAYER) {
                if (start == -1) {
                    start = slots.size();
                    addStandardInventorySlots(inv, c.x(), c.y());
                }
                continue;
            }
            addSlot(new Slot(tile, c.index(), c.x(), c.y(), Slot.Section.CONTAINER) {
                @Override public int getMaxStackSize() { return 64; }
                @Override public boolean mayPlace(ItemStack item) {
                    if (c.output()) return false;
                    if (tile instanceof TransportEntity) return tile.canPlaceItem(c.index(), item);
                    return TransportEntity.accepts(layout.name(), c.index(), item);
                }
            });
        }
        playerStart = start;
        addDataSlots(data);
    }

    int amount() { return (data.get(0) & 65535) | data.get(1) << 16; }
    String fluid() { return TankItem.fluid((data.get(2)&65535) | data.get(4)<<16); }
    boolean showSupplement() { return layout.auxiliary() || data.get(3) != 0; }
    @Override public boolean stillValid(Player user) { return owner == user && tile.stillValid(user); }
    @Override public void removed(Player user) { super.removed(user); tile.stopOpen(user); }
    private boolean authorized(Player user) {
        return user.containerMenu == this && user.isAlive() && !user.isSpectator() && stillValid(user);
    }

    @Override public void clicked(int index, int button, ContainerInput action, Player user) {
        if (!authorized(user) || index >= slots.size() || index < -1 && index != -999) return;
        super.clicked(index, button, action, user);
    }

    @Override public boolean clickMenuButton(Player player, int button) {
        if (button != 0 || !authorized(player) || !(tile instanceof TransportEntity unit)
                || !getCarried().isEmpty() || !showSupplement()) return false;
        open(player, unit, !layout.auxiliary());
        return true;
    }

    @Override public ItemStack quickMoveStack(Player user, int index) {
        if (!authorized(user) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        var source = slots.get(index);
        if (!source.hasItem() || !source.mayPickup(user)) return ItemStack.EMPTY;
        ItemStack original = source.getItem().copy(), left = original.copy();
        if (layout.cells().get(index).role() != Role.PLAYER) {
            moveItemStackTo(left, playerStart, playerStart+36, true);
        } else {
            // ContainerBase tries machine inputs before internal slots, even for a stack of upgrades.
            for (boolean modules : new boolean[]{false, true}) {
                for (boolean occupied : new boolean[]{true, false}) {
                    for (int target = 0; target < slots.size() && !left.isEmpty(); target++) {
                        var cell = layout.cells().get(target);
                        var slot = slots.get(target);
                        if (cell.role() != Role.PLAYER && cell.module() == modules && !cell.output()
                                && slot.hasItem() == occupied) slot.safeInsert(left);
                    }
                }
            }
        }
        int amount = original.getCount() - left.getCount();
        if (amount == 0) return ItemStack.EMPTY;
        source.setByPlayer(left.isEmpty() ? ItemStack.EMPTY : left, original);
        source.onTake(user, original.copyWithCount(amount));
        return original;
    }
}
