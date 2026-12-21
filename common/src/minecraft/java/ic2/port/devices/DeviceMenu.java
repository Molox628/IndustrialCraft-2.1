package ic2.port.devices;

import dev.architectury.registry.menu.ExtendedMenuDataProvider;
import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import ic2.port.energy.StorageSlots;
import ic2.port.logic.MachineCanner;
import ic2.port.transport.FluidSlots;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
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
import static ic2.port.devices.DeviceLayout.*;

/** A fixed slot map per open window, including the two old electrolyzer slots only while occupied. */
public final class DeviceMenu extends AbstractContainerMenu {
    public static RegistrySupplier<MenuType<DeviceMenu>> type;
    private static final Field[] FIELDS = Field.values();
    public final DeviceLayout layout;
    private final Container inventory;
    private final ContainerData data;

    public interface Source extends Container, ExtendedMenuDataProvider<String> {
        String panel();
        int field(Field field);
        default boolean event(Player player,int button) { return false; }
        default String panel(Player player) { return panel(); }
        @Override default String getExtraData(ServerPlayer player) { return panel(player); }
        @Override default StreamCodec<? super RegistryFriendlyByteBuf,String> getExtraDataCodec() {
            return ByteBufCodecs.STRING_UTF8;
        }
    }

    static void register() {
        var menus = DeferredRegister.create("ic2", Registries.MENU);
        type = menus.register("device", () -> MenuRegistry.ofExtended((id,inv,name) ->
                new DeviceMenu(id,inv,name,new SimpleContainer(54),new SimpleContainerData(FIELDS.length*2)),
                ByteBufCodecs.STRING_UTF8));
        menus.register();
    }

    public DeviceMenu(int id, Inventory player, Source source) {
        this(id,player,source.panel(player.player),source,new ContainerData() {
            @Override public int get(int i) { return source.field(FIELDS[i/2]) >>> (i%2*16) & 65535; }
            @Override public void set(int i,int value) {}
            @Override public int getCount() { return FIELDS.length*2; }
        });
    }

    private DeviceMenu(int id, Inventory player, String name, Container inventory, ContainerData data) {
        super(type.get(),id);
        this.inventory=inventory;
        this.data=data;
        layout=DeviceLayout.of(name);
        inventory.startOpen(player.player);
        if (layout.playerFirst()) addStandardInventorySlots(player,8,layout.height()-82);
        var mirrors = new SimpleContainer(layout.cells().size());
        for (var cell : layout.cells()) {
            if (cell.role()==Role.BOOTS) {
                addSlot(new ArmorSlot(player,player.player,EquipmentSlot.FEET,cell.slot(),cell.x(),cell.y(),
                        InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS));
                continue;
            }
            boolean mirror=cell.role()==Role.ALIAS;
            addSlot(new Slot(mirror ? mirrors : inventory,mirror ? slots.size()-layout.machineStart() : cell.slot(),
                    cell.x(),cell.y(),Slot.Section.CONTAINER) {
                @Override public boolean mayPlace(ItemStack stack) {
                    if (mirror) return slots.get(layout.canonical(index)).mayPlace(stack);
                    if (!cell.acceptsInput() || stack.isEmpty()) return false;
                    if (inventory instanceof Source) return inventory.canPlaceItem(cell.slot(),stack);
                    if (cell.role()==Role.PAYMENT) return ItemStack.isSameItemSameComponents(inventory.getItem(0),stack);
                    return accepts(layout.name(),cell.slot(),stack,value(Field.TIER),
                            MachineCanner.fluidName(value(Field.OUTPUT_FLUID)));
                }
                @Override public int getMaxStackSize() {
                    return cell.role()==Role.CONDUCTOR ? 1 : Math.min(64,super.getMaxStackSize());
                }
                @Override public int getMaxStackSize(ItemStack stack) {
                    return Math.min(getMaxStackSize(),super.getMaxStackSize(stack));
                }
                @Override public boolean mayPickup(Player player) {
                    return cell.role()!=Role.READONLY && (!mirror || slots.get(layout.canonical(index)).mayPickup(player));
                }
                @Override public ItemStack safeInsert(ItemStack stack,int count) {
                    return mirror ? slots.get(layout.canonical(index)).safeInsert(stack,count) : super.safeInsert(stack,count);
                }
            });
        }
        if (!layout.playerFirst()) addStandardInventorySlots(player,layout.guide().inventoryX(),layout.guide().inventoryY());
        addDataSlots(data);
    }

    public static boolean accepts(String name,int slot,ItemStack stack,int tier,String outputFluid) {
        if (stack.isEmpty() || stack.getCount()>stack.getMaxStackSize()) return false;
        String id=BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        return switch (name) {
            case TRADE,TRADE_ADMIN -> slot==0 || slot==1;
            case ENERGY,ENERGY_BUY -> slot==0 && name.equals(ENERGY)
                    || slot==5 && name.equals(ENERGY) && DeviceLayout.of(name).upgrade(id)
                    || slot==2 && StorageSlots.accepts(0,stack,tier);
            case CHEST -> slot>=0 && slot<54;
            case NUKE -> IndustrialCharge.accepts(slot,id);
            case HATCH -> slot==0;
            case REACTOR_PORT -> slot==0 && DeviceLayout.of(name).upgrade(id);
            case MAGNETIZER,ELECTROLYZER,LOADER -> slot==3 ? StorageSlots.accepts(1,stack,tier)
                    : slot>=5 && slot<=8 && DeviceLayout.of(name).upgrade(id);
            case EXCHANGER -> {
                if (slot>=0 && slot<10) yield id.equals("ic2:heat_conductor");
                if (slot>=14 && slot<=16) yield DeviceLayout.of(name).upgrade(id);
                yield slot==10 && LiquidExchange.PRODUCTS.containsKey(FluidSlots.contents(stack))
                        || slot==12 && FluidSlots.accepts(stack,true,outputFluid);
            }
            default -> false;
        };
    }

    public int value(Field key) { return (data.get(key.ordinal()*2)&65535) | data.get(key.ordinal()*2+1)<<16; }
    @Override public boolean stillValid(Player player) {
        return inventory.stillValid(player) && (!layout.shop() || !(inventory instanceof Source source)
                || layout.name().equals(source.panel(player)));
    }
    boolean viewing(Container expected) { return inventory==expected; }
    @Override public void removed(Player player) { super.removed(player); inventory.stopOpen(player); }
    private boolean editable(Player player) { return player.containerMenu==this && !player.isSpectator() && stillValid(player); }

    @Override public boolean clickMenuButton(Player player,int button) {
        if (!editable(player) || !(inventory instanceof Source source) || !source.event(player,button)) return false;
        broadcastChanges();
        return true;
    }

    @Override public void clicked(int index,int mouse,ContainerInput action,Player player) {
        if (!editable(player)) return;
        int position=index-layout.machineStart();
        if (position>=0 && position<layout.cells().size() && layout.cells().get(position).role()==Role.READONLY
                && action!=ContainerInput.QUICK_CRAFT) return;
        // Keep only one real stack. Drag sets and pickup-all iterate the real slot exactly once.
        super.clicked(layout.canonical(index),mouse,action,player);
    }

    @Override public ItemStack quickMoveStack(Player player,int index) {
        if (!editable(player) || index<0 || index>=slots.size()) return ItemStack.EMPTY;
        index=layout.canonical(index);
        Slot from=slots.get(index);
        if (!from.mayPickup(player) || !from.hasItem()) return ItemStack.EMPTY;
        ItemStack before=from.getItem().copy(), left=before.copy();
        int start=layout.playerStart();
        if (index<start || index>=start+36) moveItemStackTo(left,start,start+36,true);
        else {
            for (boolean dedicated : new boolean[]{true,false}) {
                boolean accepted=false;
                // Stack before using a free slot. Keep templates out of merges, even for the owner.
                for (boolean occupied : new boolean[]{true,false}) {
                    for (int i=0; i<layout.cells().size() && !left.isEmpty(); i++) {
                        var cell=layout.cells().get(i);
                        if (!cell.acceptsInput() || cell.dedicated()!=dedicated) continue;
                        var dest=slots.get(i+layout.machineStart());
                        if (dest.hasItem()!=occupied || !dest.mayPlace(left)) continue;
                        if (cell.role()==Role.TEMPLATE && occupied) continue;
                        accepted=true;
                        dest.safeInsert(left);
                    }
                }
                if (accepted) break;
            }
        }
        int moved=before.getCount()-left.getCount();
        if (moved<=0) return ItemStack.EMPTY;
        from.setByPlayer(left.isEmpty() ? ItemStack.EMPTY : left,before);
        from.onTake(player,before.copyWithCount(moved));
        return before;
    }
}
