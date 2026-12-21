package ic2.port.legacydevices;

import dev.architectury.registry.menu.ExtendedMenuDataProvider;
import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** ContainerTradingTerminal has one physical, off-panel upgrade slot. All list entries are local UI. */
public final class TerminalMenu extends AbstractContainerMenu {
    public static RegistrySupplier<MenuType<TerminalMenu>> type;
    public static final int MODULE=36;
    private final Container source;

    static void register() {
        var menus=DeferredRegister.create("ic2",Registries.MENU);
        type=menus.register("trading_terminal",()->MenuRegistry.ofExtended(
                (id,inv,pos)->new TerminalMenu(id,inv,new SimpleContainer(1)),BlockPos.STREAM_CODEC));
        menus.register();
    }
    static void open(ServerPlayer player,LegacyEntity device) {
        MenuRegistry.openExtendedMenu(player,new ExtendedMenuDataProvider<BlockPos>() {
            @Override public Component getDisplayName() { return device.getDisplayName(); }
            @Override public BlockPos getExtraData(ServerPlayer player) { return device.getBlockPos(); }
            @Override public StreamCodec<? super RegistryFriendlyByteBuf,BlockPos> getExtraDataCodec() { return BlockPos.STREAM_CODEC; }
            @Override public AbstractContainerMenu createMenu(int id,Inventory inv,Player player) {
                return new TerminalMenu(id,inv,device);
            }
        });
    }

    TerminalMenu(int id,Inventory inv,Container source) {
        super(type.get(),id);
        this.source=source;
        source.startOpen(inv.player);
        addStandardInventorySlots(inv,7,145);
        addSlot(new Slot(source,0,-100,-100,Slot.Section.CONTAINER) {
            @Override public boolean mayPlace(ItemStack stack) {
                return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals("ic2:remote_interface_upgrade");
            }
            @Override public int getMaxStackSize() { return 16; }
            @Override public int getMaxStackSize(ItemStack stack) { return Math.min(16,stack.getMaxStackSize()); }
        });
    }

    @Override public boolean stillValid(Player player) { return source.stillValid(player); }
    @Override public void removed(Player player) { super.removed(player); source.stopOpen(player); }

    @Override public ItemStack quickMoveStack(Player player,int index) {
        if (index<0 || index>MODULE || player.containerMenu!=this || player.isSpectator() || !stillValid(player))
            return ItemStack.EMPTY;
        var slot=slots.get(index);
        if (!slot.mayPickup(player) || !slot.hasItem()) return ItemStack.EMPTY;
        var original=slot.getItem().copy();
        var left=original.copy();
        if (index==MODULE) moveItemStackTo(left,0,MODULE,true);
        else slots.get(MODULE).safeInsert(left);
        int changed=original.getCount()-left.getCount();
        if (changed<=0) return ItemStack.EMPTY;
        slot.setByPlayer(left.isEmpty() ? ItemStack.EMPTY : left,original);
        slot.onTake(player,original.copyWithCount(changed));
        return original;
    }
    @Override public boolean clickMenuButton(Player player,int button) {
        if (button!=0 || quickMoveStack(player,MODULE).isEmpty()) return false;
        broadcastChanges();
        return true;
    }
}
