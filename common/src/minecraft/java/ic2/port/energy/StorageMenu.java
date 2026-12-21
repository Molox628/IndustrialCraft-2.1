package ic2.port.energy;

import dev.architectury.registry.menu.ExtendedMenuDataProvider;
import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ArmorSlot;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/** The only client input other than ordinary slot clicks is a validated button number. */
public final class StorageMenu extends AbstractContainerMenu {
    static RegistrySupplier<MenuType<StorageMenu>> type;
    private static final int FIELDS = 4;
    private static final int PLAYER = 36;
    final StorageLayout layout;
    private final Player owner;
    private final Container tile;
    private final ContainerData data;
    private final IntConsumer setMode;
    private final int sockets;

    static void register() {
        var menus = DeferredRegister.create("ic2", Registries.MENU);
        type = menus.register("power_unit", () -> MenuRegistry.ofExtended((id, inventory, name) -> {
            StorageLayout layout = StorageLayout.valueOf(name);
            return new StorageMenu(id, inventory, layout, new SimpleContainer(layout.sockets()),
                    new SimpleContainerData(FIELDS), null);
        }, ByteBufCodecs.STRING_UTF8));
        menus.register();
    }

    /** Preserve the container's normal lock and access checks, including when two players open it. */
    public static void open(Player player, BaseContainerBlockEntity tile, StorageLayout layout) {
        if (!(player instanceof ServerPlayer server) || !tile.stillValid(player)) return;
        MenuRegistry.openExtendedMenu(server, new ExtendedMenuDataProvider<String>() {
            @Override public String getExtraData(ServerPlayer user) { return layout.name(); }
            @Override public StreamCodec<? super RegistryFriendlyByteBuf, String> getExtraDataCodec() {
                return ByteBufCodecs.STRING_UTF8;
            }
            @Override public Component getDisplayName() { return tile.getDisplayName(); }
            @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player user) {
                return tile.stillValid(user) ? tile.createMenu(id, inv, user) : null;
            }
        });
    }

    public static StorageMenu server(int id, Inventory player, StorageLayout layout, BaseContainerBlockEntity tile,
                                     IntSupplier energy, IntSupplier mode, IntConsumer setMode) {
        return new StorageMenu(id, player, layout, tile, new ContainerData() {
            @Override public int get(int key) {
                return switch (key) {
                    case 0 -> energy.getAsInt() & 65535;
                    case 1 -> energy.getAsInt() >>> 16;
                    case 2 -> mode.getAsInt();
                    case 3 -> tile.getBlockState().getValue(LIT) ? 1 : 0;
                    default -> throw new IndexOutOfBoundsException(key);
                };
            }
            @Override public void set(int key, int value) {}
            @Override public int getCount() { return FIELDS; }
        }, setMode);
    }

    private StorageMenu(int id, Inventory inv, StorageLayout layout, Container tile, ContainerData data,
                        IntConsumer setMode) {
        super(type.get(), id);
        owner = inv.player;
        this.layout = layout;
        this.tile = tile;
        this.data = data;
        this.setMode = setMode;
        tile.startOpen(inv.player);
        var first = layout.cell(0);
        addStandardInventorySlots(inv, first.x(), first.y());
        sockets = PLAYER + layout.armorSlots();
        // Vanilla armor slots reference the player's equipment and enforce Binding Curse.
        for (int i = PLAYER; i < sockets; i++) {
            var c = layout.cell(i);
            var slot = switch (c.index()) {
                case 36 -> new ArmorSlot(inv, inv.player, EquipmentSlot.FEET, c.index(), c.x(), c.y(), InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS);
                case 37 -> new ArmorSlot(inv, inv.player, EquipmentSlot.LEGS, c.index(), c.x(), c.y(), InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS);
                case 38 -> new ArmorSlot(inv, inv.player, EquipmentSlot.CHEST, c.index(), c.x(), c.y(), InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE);
                case 39 -> new ArmorSlot(inv, inv.player, EquipmentSlot.HEAD, c.index(), c.x(), c.y(), InventoryMenu.EMPTY_ARMOR_SLOT_HELMET);
                default -> throw new IllegalArgumentException("Unknown armor slot " + c.index());
            };
            addSlot(slot);
        }
        for (int i = sockets; i < layout.slots(); i++) {
            var c = layout.cell(i);
            addSlot(new Slot(tile, c.index(), c.x(), c.y(), Slot.Section.CONTAINER) {
                @Override public int getMaxStackSize() { return 64; }
                @Override public boolean mayPlace(ItemStack stack) {
                    return setMode == null ? StorageSlots.accepts(getContainerSlot(), stack, layout.tier)
                            : tile.canPlaceItem(getContainerSlot(), stack);
                }
            });
        }
        addDataSlots(data);
    }

    int energy() { return StorageLayout.join(data.get(0), data.get(1)); }
    int mode() { return data.get(2); }
    boolean active() { return data.get(3) != 0; }

    @Override public boolean stillValid(Player player) { return owner == player && tile.stillValid(player); }
    @Override public void removed(Player player) { super.removed(player); tile.stopOpen(player); }

    private boolean authorized(Player player) {
        return player.containerMenu == this && !player.isSpectator() && player.isAlive() && stillValid(player);
    }

    @Override public void clicked(int index, int button, ContainerInput action, Player user) {
        if (!authorized(user) || index >= slots.size() || index < -1 && index != -999) return;
        super.clicked(index, button, action, user);
    }

    @Override public boolean clickMenuButton(Player player, int button) {
        if (!authorized(player) || setMode == null || !(tile instanceof BaseContainerBlockEntity block)
                || !player.level().mayInteract(player, block.getBlockPos())) return false;
        int next = layout.requestedMode(mode(), button);
        if (next < 0) return false;
        setMode.accept(next);
        if (!layout.transformer) player.sendOverlayMessage(Component.translatable(layout.modeKey(next)));
        broadcastChanges();
        return true;
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!authorized(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot from = slots.get(index);
        if (!from.hasItem() || !from.isActive() || !from.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack original = from.getItem().copy();
        ItemStack left = original.copy();
        if (index >= sockets) {
            // A charged piece returns to its vacant armor slot before the main inventory.
            for (int i = PLAYER; i < sockets && !left.isEmpty(); i++) slots.get(i).safeInsert(left);
            if (!left.isEmpty()) moveItemStackTo(left, 0, PLAYER, true);
        } else {
            // ContainerBase considers worn armor part of the player inventory. Only the EU
            // sockets are valid shift destinations. A transformer has no such destinations.
            for (boolean occupied : new boolean[]{true, false}) {
                for (int i = sockets; i < slots.size() && !left.isEmpty(); i++) {
                    var target = slots.get(i);
                    if (target.hasItem() == occupied) target.safeInsert(left);
                }
            }
        }
        int moved = original.getCount() - left.getCount();
        if (moved <= 0) return ItemStack.EMPTY;
        from.setByPlayer(left.isEmpty() ? ItemStack.EMPTY : left, original);
        from.onTake(player, original.copyWithCount(moved));
        return original;
    }
}
