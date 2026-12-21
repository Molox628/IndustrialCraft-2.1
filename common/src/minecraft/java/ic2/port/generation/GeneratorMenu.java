package ic2.port.generation;

import dev.architectury.registry.menu.ExtendedMenuDataProvider;
import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import ic2.port.IndustrialInventory;
import java.util.ArrayList;
import java.util.List;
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

/** Ordered client view over the saved container. Only the boiler accepts button events. */
public final class GeneratorMenu extends AbstractContainerMenu {
    public enum Reading {
        ENERGY, CAPACITY, INPUT, OUTPUT, INPUT_ID, OUTPUT_ID, FUEL, FULL_FUEL, ACTIVE,
        HEAT, MAXIMUM, RATE, TEMPERATURE, PRESSURE, FLOW, SCALE, PROGRESS, VENTING, TURBINE, TIER, EXTERNAL_STEAM,
        THROTTLED, BLOCKED_BY_WATER
    }
    public interface Source {
        String generatorName();
        int reading(Reading metric);
        default boolean adjustBoiler(GeneratorLayout.Adjustment control) { return false; }
    }
    static RegistrySupplier<MenuType<GeneratorMenu>> type;
    private static final int WORDS=Reading.values().length*2;
    private static final List<String> FLUIDS=java.util.stream.Stream.concat(java.util.stream.Stream.of("","c:steam","c:oil","c:fuel","c:ethanol","c:biomass","ic2:oil","ic2:fuel","ic2:bioethanol"),
            ic2.port.logic.FluidContainers.CELLS.values().stream().distinct().sorted()).toList();
    private final Player owner;
    private final Container tile;
    private final ContainerData data;
    private final int playerStart, playerEnd;
    public final GeneratorLayout layout;
    final List<GeneratorLayout.Cell> extra;
    final int height;

    public static int encode(String id) {
        if (id.endsWith(":steam") && !id.equals("ic2:steam")) id="c:steam";
        return Math.max(0,FLUIDS.indexOf(id));
    }
    String fluid(Reading field) {
        return decode(value(field));
    }
    static String decode(int index) {
        return index>0 && index<FLUIDS.size()?FLUIDS.get(index):"";
    }

    static void register() {
        var menus=DeferredRegister.create("ic2",Registries.MENU);
        type=menus.register("generation",()->MenuRegistry.ofExtended((id,player,key)->{
            int slash=key.indexOf('/');
            return new GeneratorMenu(id,player,GeneratorLayout.of(key.substring(0,slash)),
                    new SimpleContainer(18),Integer.parseInt(key.substring(slash+1)));
        },ByteBufCodecs.STRING_UTF8));
        menus.register();
    }

    /** Saved items outside a layout remain accessible for extraction but can never be refilled. */
    private static int recovery(GeneratorLayout layout,Container tile) {
        int mask=0;
        for(int i=0;i<tile.getContainerSize();i++)
            if (!tile.getItem(i).isEmpty()) mask|=1<<i;
        return mask & ~layout.mask();
    }

    public static void open(Player player,IndustrialInventory tile) {
        if (!(player instanceof ServerPlayer server) || !tile.stillValid(server)) return;
        var layout=GeneratorLayout.of(((Source)tile).generatorName());
        String key=layout.name()+"/"+recovery(layout,tile);
        MenuRegistry.openExtendedMenu(server,new ExtendedMenuDataProvider<String>() {
            @Override public String getExtraData(ServerPlayer user) { return key; }
            @Override public StreamCodec<? super RegistryFriendlyByteBuf,String> getExtraDataCodec() {
                return ByteBufCodecs.STRING_UTF8;
            }
            @Override public Component getDisplayName() { return tile.getDisplayName(); }
            @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player user) {
                return user==player && inv.player==user && tile.stillValid(user) ? tile.createMenu(id,inv,user) : null;
            }
        });
    }

    public static GeneratorMenu server(int id,Inventory player,IndustrialInventory tile) {
        var layout=GeneratorLayout.of(((Source)tile).generatorName());
        return new GeneratorMenu(id,player,layout,tile,recovery(layout,tile));
    }

    private GeneratorMenu(int id,Inventory player,GeneratorLayout layout,Container tile,int mask) {
        super(type.get(),id);
        owner=player.player;
        this.tile=tile;
        this.layout=layout;
        tile.startOpen(player.player);
        int playerSlots=layout.playerInventory()?36:0;
        playerStart=layout.playerFirst()?0:layout.cells().size();
        playerEnd=playerStart+playerSlots;
        if (layout.playerFirst() && playerSlots>0) addStandardInventorySlots(player,8,layout.playerY());
        for (var cell:layout.cells()) addCell(cell);
        if (!layout.playerFirst() && playerSlots>0) addStandardInventorySlots(player,8,layout.playerY());
        var migration=new ArrayList<GeneratorLayout.Cell>();
        mask &= ~layout.mask();
        for (int i=0;i<tile.getContainerSize();i++) if ((mask & (1<<i))!=0) {
            int n=migration.size();
            var cell=new GeneratorLayout.Cell(i,8+(n%9)*18,layout.height()-2+n/9*18,"recover");
            migration.add(cell);
            addCell(cell);
        }
        extra=List.copyOf(migration);
        height=layout.height()+18*Math.ceilDiv(extra.size(),9);
        data=tile instanceof Source source ? new ContainerData() {
            private final Reading[] metrics=Reading.values();
            @Override public int getCount() { return WORDS; }
            @Override public void set(int index,int value) {}
            @Override public int get(int index) {
                int value=source.reading(metrics[index/2]);
                return (index&1)==0 ? value&65535 : value>>>16;
            }
        } : new SimpleContainerData(WORDS);
        addDataSlots(data);
    }

    private void addCell(GeneratorLayout.Cell cell) {
        addSlot(new Slot(tile,cell.index(),cell.x(),cell.y(),Slot.Section.CONTAINER) {
            @Override public boolean mayPlace(ItemStack stack) {
                if (cell.output()) return false;
                if (tile instanceof Source) return tile.canPlaceItem(cell.index(),stack);
                return GeneratorInventory.accepts(layout.name(),cell,stack,value(Reading.TIER),fluid(Reading.INPUT_ID));
            }
            @Override public int getMaxStackSize() { return cell.maxCount(); }
        });
    }
    public int value(Reading field) {
        int i=field.ordinal()*2;
        return (data.get(i)&65535) | data.get(i+1)<<16;
    }
    @Override public boolean stillValid(Player player) { return player==owner && tile.stillValid(player); }
    @Override public void removed(Player player) { super.removed(player);tile.stopOpen(player); }

    private boolean authorized(Player player) {
        return player.containerMenu==this && player.isAlive() && !player.isSpectator() && stillValid(player);
    }
    @Override public boolean clickMenuButton(Player player,int button) {
        if (!authorized(player) || !layout.name().equals("steam_generator") || !(tile instanceof IndustrialInventory block)
                || !player.level().mayInteract(player,block.getBlockPos()) || button<0
                || button>=GeneratorLayout.CONTROLS.size()) return false;
        return ((Source)tile).adjustBoiler(GeneratorLayout.CONTROLS.get(button));
    }
    @Override public void clicked(int index,int button,ContainerInput type,Player player) {
        if (!authorized(player) || index>=slots.size() || index < -1 && index != -999) return;
        super.clicked(index,button,type,player);
    }
    @Override public ItemStack quickMoveStack(Player player,int index) {
        if (!authorized(player) || index<0 || index>=slots.size() || playerStart==playerEnd) return ItemStack.EMPTY;
        var source=slots.get(index);
        if (!source.hasItem() || !source.mayPickup(player)) return ItemStack.EMPTY;
        var before=source.getItem().copy();
        var left=before.copy();
        if (index<playerStart || index>=playerEnd) {
            moveItemStackTo(left,playerStart,playerEnd,true);
        } else {
            // IC2 ContainerBase: merge, then populate empty slots. External inputs precede
            // player-only slots (upgrades, discharge). Rejected items stay where they were.
            int first=layout.playerFirst()?playerEnd:0;
            for (int pass=0;pass<4 && !left.isEmpty();pass++) {
                for (int i=0;i<layout.cells().size() && !left.isEmpty();i++) {
                    var target=getSlot(first+i);
                    if ((pass&1)==0 && !target.hasItem()) continue;
                    if (pass<2 && !GeneratorInventory.external(layout.cells().get(i))) continue;
                    target.safeInsert(left);
                }
            }
        }
        int moved=before.getCount()-left.getCount();
        if (moved<=0) return ItemStack.EMPTY;
        source.setByPlayer(left.isEmpty()?ItemStack.EMPTY:left,before);
        source.onTake(player,before.copyWithCount(moved));
        return before;
    }
}
