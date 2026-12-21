package ic2.port.automation;

import dev.architectury.networking.NetworkManager;
import dev.architectury.platform.Platform;
import dev.architectury.registry.menu.ExtendedMenuDataProvider;
import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import dev.architectury.utils.Env;
import ic2.port.transport.TankItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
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
import static ic2.port.automation.Automation.*;
import static ic2.port.automation.AutomationLayout.Role;

/** The server receives a click or a control ID, never a proposed sample, recipe, route list or item count. */
public final class AutomationMenu extends AbstractContainerMenu {
    static RegistrySupplier<MenuType<AutomationMenu>> type;
    private static final int FIELDS = 22;
    final AutomationLayout layout;
    private final Player owner;
    private final Container inventory;
    private final ContainerData data;
    private final SimpleContainer samples;
    private ItemStack preview = ItemStack.EMPTY;

    /** The preview includes actual components. It is not a slot and cannot be picked up, swapped or cloned. */
    private record Preview(int id, ItemStack result) implements CustomPacketPayload {
        static final Type<Preview> TYPE = new Type<>(Identifier.fromNamespaceAndPath("ic2","batch_preview"));
        static final StreamCodec<RegistryFriendlyByteBuf,Preview> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT,Preview::id,ItemStack.OPTIONAL_STREAM_CODEC,Preview::result,Preview::new);
        @Override public Type<Preview> type() { return TYPE; }
    }

    static void register() {
        var menus = DeferredRegister.create("ic2",Registries.MENU);
        type = menus.register("automation",() -> MenuRegistry.ofExtended((id,inv,name) -> {
            boolean recovery = name.startsWith("+");
            var kind = Automation.valueOf(recovery ? name.substring(1) : name);
            return new AutomationMenu(id,inv,AutomationLayout.of(kind,recovery),new SimpleContainer(kind.rows*9),
                    new SimpleContainer(kind.sampleCount()),new SimpleContainerData(FIELDS));
        }, ByteBufCodecs.STRING_UTF8));
        menus.register();
        if (Platform.getEnvironment() == Env.SERVER) NetworkManager.registerS2CPayloadType(Preview.TYPE,Preview.CODEC);
        else NetworkManager.registerS2C(Preview.TYPE,Preview.CODEC,(packet,context) -> context.queue(() -> {
            var player = context.getPlayer();
            if (player != null && player.containerMenu instanceof AutomationMenu menu && menu.containerId == packet.id
                    && menu.layout.kind() == BATCH_CRAFTER && !menu.layout.recovery()) menu.preview = packet.result;
        }));
    }

    static void open(Player player, AutomationEntity tile, boolean recovery) {
        if (!(player instanceof ServerPlayer server) || !tile.stillValid(player) || recovery && !tile.hasRetired()) return;
        MenuRegistry.openExtendedMenu(server,new ExtendedMenuDataProvider<String>() {
            @Override public String getExtraData(ServerPlayer user) {
                return (recovery ? "+" : "") + tile.kind.name();
            }
            @Override public StreamCodec<? super RegistryFriendlyByteBuf,String> getExtraDataCodec() {
                return ByteBufCodecs.STRING_UTF8;
            }
            @Override public Component getDisplayName() {
                return recovery ? Component.translatable("gui.ic2.transport.recovery") : tile.getDisplayName();
            }
            @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player user) {
                if (user != player || !tile.stillValid(user)) return null;
                if (!recovery) return tile.createMenu(id,inv,user);
                return tile.canOpen(user) && tile.hasRetired() ? server(id,inv,tile,true) : null;
            }
        });
    }

    static AutomationMenu server(int id, Inventory inv, AutomationEntity tile, boolean recovery) {
        return new AutomationMenu(id,inv,AutomationLayout.of(tile.kind,recovery),tile,tile.samples,readings(tile));
    }

    private static ContainerData readings(AutomationEntity tile) {
        return new ContainerData() {
            @Override public int get(int index) {
                return switch (index) {
                    case 0 -> tile.eu & 65535;
                    case 1 -> tile.eu >>> 16;
                    case 2 -> tile.rates.capacity() & 65535;
                    case 3 -> tile.rates.capacity() >>> 16;
                    case 4 -> tile.progress;
                    case 5 -> tile.rates.duration();
                    case 6 -> tile.rates.tier();
                    case 7 -> TankItem.code(tile.fluidId()) & 65535;
                    case 21 -> TankItem.code(tile.fluidId()) >>> 16;
                    case 8 -> tile.tank == null ? 0 : tile.tank.amount();
                    case 9 -> tile.rate;
                    case 10 -> tile.mode ? 1 : 0;
                    case 11 -> tile.fallback.get3DDataValue();
                    case 12 -> tile.connections();
                    case 13 -> tile.face().get3DDataValue();
                    case 14,15,16,17,18 -> tile.priority.get(index-14)+1;
                    case 19 -> tile.hasRetired() ? 1 : 0;
                    case 20 -> tile.disabled ? 1 : 0;
                    default -> throw new IndexOutOfBoundsException(index);
                };
            }
            @Override public void set(int index,int value) {}
            @Override public int getCount() { return FIELDS; }
        };
    }

    private AutomationMenu(int id, Inventory player, AutomationLayout layout, Container inventory,
                           SimpleContainer samples, ContainerData data) {
        super(type.get(),id);
        owner = player.player;
        this.layout = layout;
        this.inventory = inventory;
        this.samples = samples;
        this.data = data;
        inventory.startOpen(owner);
        var first = layout.cells().getFirst();
        addStandardInventorySlots(player,first.x(),first.y());
        for (int i = 36; i < layout.cells().size(); i++) {
            var c = layout.cells().get(i);
            if (c.role() == Role.SAMPLE) {
                addSlot(new Slot(samples,c.slot(),c.x(),c.y(),Slot.Section.CONTAINER) {
                    @Override public boolean mayPlace(ItemStack item) { return false; }
                    @Override public boolean mayPickup(Player user) { return false; }
                    @Override public ItemStack remove(int count) { return ItemStack.EMPTY; }
                    @Override public int getMaxStackSize() { return layout.kind() == BATCH_CRAFTER ? 1 : 64; }
                });
            } else {
                addSlot(new Slot(inventory,c.slot(),c.x(),c.y(),Slot.Section.CONTAINER) {
                    @Override public int getMaxStackSize() { return 64; }
                    @Override public boolean mayPlace(ItemStack stack) {
                        if (c.output() || disabled()) return false;
                        if (inventory instanceof AutomationEntity) return inventory.canPlaceItem(c.slot(),stack);
                        int tier = layout.kind() == SORTING_MACHINE ? layout.kind().tier : data.get(6);
                        if (layout.kind() == BATCH_CRAFTER && c.role() == Role.INPUT && samples.getItem(c.slot()).isEmpty())
                            return false;
                        return AutomationEntity.accepts(layout.kind(),c.slot(),stack,tier,fluid());
                    }
                });
            }
        }
        addDataSlots(data);
    }

    int energy() { return (data.get(0) & 65535) | data.get(1) << 16; }
    int capacity() { return (data.get(2) & 65535) | data.get(3) << 16; }
    int progress() { return data.get(4); }
    int duration() { return Math.max(1,data.get(5)); }
    String fluid() { return TankItem.fluid((data.get(7)&65535) | data.get(21)<<16); }
    int amount() { return data.get(8); }
    int rate() { return data.get(9); }
    boolean mode() { return data.get(10) == 1; }
    int fallback() { return data.get(11); }
    boolean connected(int side) { return (data.get(12) & (1 << side)) != 0; }
    int facing() { return data.get(13); }
    int priority(int row) { return data.get(14+row)-1; }
    boolean showRecovery() { return layout.recovery() || data.get(19) == 1; }
    boolean disabled() { return data.get(20) == 1; }
    ItemStack preview() { return preview; }

    @Override public void broadcastChanges() {
        super.broadcastChanges();
        if (layout.recovery() || layout.kind() != BATCH_CRAFTER || !(inventory instanceof AutomationEntity machine)
                || !(owner instanceof ServerPlayer user) || owner.containerMenu != this || !stillValid(user)) return;
        ItemStack result = machine.disabled ? ItemStack.EMPTY : machine.batch.preview(user.level());
        if (!ItemStack.matches(result,preview)) {
            preview = result.copy();
            NetworkManager.sendToPlayer(user,new Preview(containerId,preview));
        }
    }

    @Override public boolean stillValid(Player user) { return user == owner && inventory.stillValid(user); }
    @Override public void removed(Player user) { super.removed(user); inventory.stopOpen(user); }
    private boolean authorized(Player user) {
        return user.containerMenu == this && user.isAlive() && !user.isSpectator() && stillValid(user);
    }
    private boolean mayConfigure(Player user, AutomationEntity tile) {
        return authorized(user) && user.level().mayInteract(user,tile.getBlockPos())
                && user.isWithinBlockInteractionRange(tile.getBlockPos(),1);
    }

    @Override public boolean clickMenuButton(Player player, int button) {
        if (!(inventory instanceof AutomationEntity tile) || !mayConfigure(player,tile)) return false;
        if (button == AutomationLayout.PAGE && showRecovery() && getCarried().isEmpty()) {
            open(player,tile,!layout.recovery());
            return true;
        }
        if (layout.recovery() || !tile.configure(button)) return false;
        broadcastChanges();
        return true;
    }

    @Override public boolean canDragTo(Slot slot) { return slot.container != samples && super.canDragTo(slot); }
    @Override public boolean canTakeItemForPickAll(ItemStack item, Slot slot) {
        return slot.container != samples && super.canTakeItemForPickAll(item,slot);
    }
    @Override public void clicked(int index, int button, ContainerInput action, Player user) {
        if (!authorized(user) || index >= slots.size() || index < -1 && index != -999) return;
        if (index >= 0 && slots.get(index).container == samples) {
            if (action == ContainerInput.PICKUP && (button == 0 || button == 1)
                    && inventory instanceof AutomationEntity tile && mayConfigure(user,tile)) {
                tile.editSample(layout.cells().get(index).slot(),getCarried(),button == 1);
                broadcastChanges();
            }
            return;
        }
        super.clicked(index,button,action,user);
        if (inventory instanceof AutomationEntity tile) tile.refreshRates();
    }

    @Override public ItemStack quickMoveStack(Player user, int index) {
        if (!authorized(user) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        var source = slots.get(index);
        if (source.container == samples || !source.hasItem() || !source.mayPickup(user)) return ItemStack.EMPTY;
        ItemStack original = source.getItem().copy(), left = original.copy();
        if (index >= 36) moveItemStackTo(left,0,36,true);
        else {
            // The original crafter's shift-click only balances recipe columns. Other machines try inputs first.
            Role[] order = layout.kind() == BATCH_CRAFTER
                    ? new Role[]{Role.INPUT} : new Role[]{Role.INPUT,Role.BATTERY,Role.UPGRADE};
            for (Role role : order) for (boolean occupied : new boolean[]{true,false}) {
                for (int i = 36; i < slots.size() && !left.isEmpty(); i++)
                    if (layout.cells().get(i).role() == role && slots.get(i).hasItem() == occupied)
                        slots.get(i).safeInsert(left);
            }
        }
        int transferred = original.getCount() - left.getCount();
        if (transferred == 0) return ItemStack.EMPTY;
        source.setByPlayer(left.isEmpty() ? ItemStack.EMPTY : left,original);
        source.onTake(user,original.copyWithCount(transferred));
        if (inventory instanceof AutomationEntity tile && tile.batch != null
                && user.level() instanceof net.minecraft.server.level.ServerLevel server) tile.batch.balance(server);
        return original;
    }
}
