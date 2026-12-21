package ic2.port.matter;

import dev.architectury.registry.menu.ExtendedMenuDataProvider;
import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import ic2.port.energy.StorageSlots;
import ic2.port.transport.FluidSlots;
import java.util.BitSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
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

import static ic2.port.matter.MatterLayout.*;
import static ic2.port.matter.MatterLayout.Field.*;

/** Immutable slot order. The nine assembly guide icons exist only as a mask, never as physical stacks. */
public final class MatterMenu extends AbstractContainerMenu {
    public static RegistrySupplier<MenuType<MatterMenu>> type;
    private static final Field[] FIELDS = Field.values();
    public final MatterLayout layout;
    private final Container inventory;
    private final ContainerData data;

    /** Snapshot the server's resolved recipe graph for prediction. The server checks the live graph on every insertion. */
    public record Setup(String name,byte[] available) {
        static final StreamCodec<RegistryFriendlyByteBuf,Setup> CODEC=StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8,Setup::name,ByteBufCodecs.byteArray(1<<20),Setup::available,Setup::new);
    }

    public interface Source extends Container, ExtendedMenuDataProvider<Setup> {
        String panel();
        int field(Field field);
        default boolean event(int button) { return false; }
        default boolean stencil(int index, boolean present) { return false; }
        @Override default Setup getExtraData(ServerPlayer player) {
            if (!panel().equals(SCANNER)) return new Setup(panel(),new byte[0]);
            var index=WorldIndex.get(player.level());
            var allowed=new BitSet();
            for (var item : BuiltInRegistries.ITEM) {
                String id=BuiltInRegistries.ITEM.getKey(item).toString();
                if (!index.find(id).isEmpty()) allowed.set(BuiltInRegistries.ITEM.getId(item));
            }
            return new Setup(panel(),allowed.toByteArray());
        }
        @Override default StreamCodec<? super RegistryFriendlyByteBuf,Setup> getExtraDataCodec() { return Setup.CODEC; }
    }

    static void register() {
        var menus = DeferredRegister.create("ic2", Registries.MENU);
        type = menus.register("matter", () -> MenuRegistry.ofExtended((id, inv, name) ->
                new MatterMenu(id,inv,name,new SimpleContainer(27),new SimpleContainerData(FIELDS.length*2)),
                Setup.CODEC));
        menus.register();
    }

    public MatterMenu(int id, Inventory player, Source source) {
        this(id,player,new Setup(source.panel(),new byte[0]),source,new ContainerData() {
            @Override public int get(int i) { return source.field(FIELDS[i/2]) >>> (i%2*16) & 65535; }
            @Override public void set(int i, int value) {}
            @Override public int getCount() { return FIELDS.length*2; }
        });
    }

    private MatterMenu(int id, Inventory player, Setup setup, Container inventory, ContainerData data) {
        super(type.get(),id);
        this.inventory = inventory;
        this.data = data;
        layout = MatterLayout.of(setup.name());
        BitSet scannable=BitSet.valueOf(setup.available());
        var icons = new SimpleContainer(9);
        inventory.startOpen(player.player);
        if (layout.playerStart()==0) addStandardInventorySlots(player,8,layout.height()-82);
        for (var cell : layout.cells()) {
            boolean ghost = cell.group() == Group.GHOST;
            addSlot(new Slot(ghost ? icons : inventory,cell.slot(),cell.x(),cell.y(),Slot.Section.CONTAINER) {
                @Override public boolean mayPlace(ItemStack stack) {
                    if (!cell.writable() || stack.isEmpty()) return false;
                    if (inventory instanceof Source) return inventory.canPlaceItem(cell.slot(),stack);
                    if (layout.name().equals(SCANNER) && cell.slot()==0
                            && !scannable.get(BuiltInRegistries.ITEM.getId(stack.getItem()))) return false;
                    return accepts(layout.name(),cell.slot(),stack,value(TIER),value(MASK),value(TANK));
                }
                @Override public int getMaxStackSize() {
                    return ghost || layout.name().equals(SCANNER) && cell.slot()==0 ? 1 : Math.min(64,super.getMaxStackSize());
                }
                @Override public int getMaxStackSize(ItemStack stack) {
                    return Math.min(getMaxStackSize(),super.getMaxStackSize(stack));
                }
                @Override public boolean mayPickup(Player player) { return !ghost; }
            });
        }
        if (layout.playerStart()!=0) addStandardInventorySlots(player,8,layout.height()-82);
        addDataSlots(data);
    }

    public static boolean accepts(String name, int slot, ItemStack stack, int tier, int mask) {
        return accepts(name,slot,stack,tier,mask,0);
    }

    static boolean accepts(String name, int slot, ItemStack stack, int tier, int mask, int tank) {
        if (stack.isEmpty() || stack.getCount()>stack.getMaxStackSize()) return false;
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        if (slot >= 5 && slot <= 8) return id.startsWith("ic2:") && upgrades(name).contains(id.substring(4));
        if (slot == 3) return !name.equals(STORAGE) && !name.equals(GENERATOR) && StorageSlots.accepts(1,stack,tier);
        if (slot == 2 && (name.equals(SCANNER) || name.equals(STORAGE))) return id.equals("ic2:crystal_memory");
        if (slot==2 && name.equals(GENERATOR))
            return FluidSlots.accepts(stack,true,tank>0 ? "ic2:uu_matter" : "");
        if (slot==0 && name.equals(REPLICATOR)) return FluidSlots.accepts(stack,false,"ic2:uu_matter");
        if (name.equals(SCANNER) && slot==0 && id.startsWith("ic2:")) {
            // A charge changes the battery sprite. Neither the EU nor arbitrary stack contents
            // are part of the replicated sample. Reject containers, names and unrelated data.
            var patch=stack.getComponentsPatch();
            if (patch.isEmpty()) return true;
            if (!patch.forget(t -> t==DataComponents.CUSTOM_DATA || t==DataComponents.CUSTOM_MODEL_DATA).isEmpty())
                return false;
            var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
            return tag.keySet().stream().allMatch(k -> k.equals("ic2Charge") || k.equals("ic2StoredEu"));
        }
        if (!stack.getComponentsPatch().isEmpty()) return false;
        return switch (name) {
            case GENERATOR, MASS -> slot == 0 && (id.equals("ic2:scrap") || id.equals("ic2:scrap_box"));
            case SCANNER -> slot == 0;
            case BENCH -> slot >= 0 && slot <= 20 && slot%9 < 3 && id.equals("ic2:matter")
                    && (mask & 1 << (slot/9*3+slot%9)) != 0;
            default -> false;
        };
    }

    public int value(Field key) { return (data.get(key.ordinal()*2)&65535) | data.get(key.ordinal()*2+1)<<16; }
    public boolean enabled(int button) { return MatterLayout.enabled(layout.name(),button,value(STATE),value(MODE),value(SIZE)); }
    @Override public boolean stillValid(Player player) { return inventory.stillValid(player); }
    @Override public void removed(Player player) { super.removed(player); inventory.stopOpen(player); }
    private boolean editable(Player player) { return player.containerMenu == this && !player.isSpectator() && stillValid(player); }

    @Override public boolean clickMenuButton(Player player, int button) {
        if (!editable(player) || !(inventory instanceof Source source) || !enabled(button)) return false;
        boolean changed = source.event(button);
        if (changed) broadcastChanges();
        return changed;
    }

    @Override public void clicked(int index, int mouse, ContainerInput action, Player player) {
        if (!editable(player)) return;
        int local=layout.machineSlot(index);
        if (local<0 || layout.cells().get(local).group()!=Group.GHOST) {
            super.clicked(index,mouse,action,player);
            return;
        }
        if (action != ContainerInput.PICKUP || mouse<0 || mouse>1 || !(inventory instanceof Source source)) return;
        ItemStack held = getCarried();
        if (!held.isEmpty() && (!held.getComponentsPatch().isEmpty()
                || !BuiltInRegistries.ITEM.getKey(held.getItem()).toString().equals("ic2:matter"))) return;
        if (source.stencil(layout.cells().get(local).slot(),!held.isEmpty())) broadcastChanges();
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!editable(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot from = slots.get(index);
        if (!from.mayPickup(player) || !from.hasItem()) return ItemStack.EMPTY;
        ItemStack before = from.getItem().copy(), left = before.copy();
        if (layout.machineSlot(index)>=0) moveItemStackTo(left,layout.playerStart(),layout.playerStart()+36,true);
        else {
            for (boolean sockets : new boolean[]{true,false}) {
                boolean accepted = false;
                // ContainerBase tries a partially filled matching slot before any empty slot.
                for (boolean occupied : new boolean[]{true,false}) {
                    for (int i=0; i<layout.cells().size() && !left.isEmpty(); i++) {
                        var group = layout.cells().get(i).group();
                        if (sockets != (group == Group.UPGRADE || group == Group.DISCHARGE || group == Group.DISK)) continue;
                        var dest = slots.get(layout.machineStart()+i);
                        if (dest.hasItem()!=occupied || !dest.mayPlace(left)) continue;
                        accepted = true;
                        dest.safeInsert(left);
                    }
                }
                if (accepted) break;
            }
        }
        int moved = before.getCount()-left.getCount();
        if (moved <= 0) return ItemStack.EMPTY;
        from.setByPlayer(left.isEmpty() ? ItemStack.EMPTY : left,before);
        from.onTake(player,before.copyWithCount(moved));
        return before;
    }
}
