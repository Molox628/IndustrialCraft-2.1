package ic2.port.devices;

import dev.architectury.registry.menu.ExtendedMenuDataProvider;
import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import java.util.List;
import java.util.BitSet;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.StackedItemContents;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Physical slots 0..17 remain the original storage. The persistent work grids occupy 18..30. */
public final class WorkbenchMenu extends AbstractContainerMenu {
    public static RegistrySupplier<MenuType<WorkbenchMenu>> type;
    public static final String NAME = "industrial_workbench";
    public static final int SIZE = 31, CLEAR = 6;
    private static final int BUFFER = 46, BUFFER_END = 64;
    private final Player owner;
    private final Container bench;
    private final Grid[] grids;
    public final BlockPos pos;
    private final BitSet hammerInputs, cutterInputs;

    /** Synchronize the server's two tool recipes, including tag changes from active data packs. */
    private record Setup(BlockPos pos,byte[] hammer,byte[] cutter) {
        static final StreamCodec<RegistryFriendlyByteBuf,Setup> CODEC=StreamCodec.composite(
                BlockPos.STREAM_CODEC,Setup::pos,ByteBufCodecs.byteArray(1<<20),Setup::hammer,
                ByteBufCodecs.byteArray(1<<20),Setup::cutter,Setup::new);

        static byte[] candidates(ServerLevel level,String toolId) {
            var allowed=new BitSet();
            var tool=new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(toolId)));
            for (var holder : level.getServer().getRecipeManager().getRecipes()) {
                if (!(holder.value() instanceof net.minecraft.world.item.crafting.CraftingRecipe recipe)) continue;
                var ingredients=recipe.placementInfo().ingredients();
                if (ingredients.size()!=2) continue;
                for (int i=0; i<2; i++) if (ingredients.get(i).test(tool)) {
                    ingredients.get(1-i).items().forEach(value->{
                        var input=CraftingInput.of(2,1,List.of(tool,new ItemStack(value)));
                        if (recipe.matches(input,level)) allowed.set(BuiltInRegistries.ITEM.getId(value.value()));
                    });
                }
            }
            return allowed.toByteArray();
        }
    }

    static void register() {
        var menus = DeferredRegister.create("ic2",Registries.MENU);
        type = menus.register(NAME,() -> MenuRegistry.ofExtended((id,inv,pos) ->
                new WorkbenchMenu(id,inv,new SimpleContainer(SIZE),pos),Setup.CODEC));
        menus.register();
    }

    static void open(ServerPlayer player, DeviceEntity tile) {
        MenuRegistry.openExtendedMenu(player,new ExtendedMenuDataProvider<Setup>() {
            @Override public Component getDisplayName() { return tile.getDisplayName(); }
            @Override public Setup getExtraData(ServerPlayer player) {
                return new Setup(tile.getBlockPos(),Setup.candidates(player.level(),"ic2:forge_hammer"),
                        Setup.candidates(player.level(),"ic2:cutter"));
            }
            @Override public StreamCodec<? super RegistryFriendlyByteBuf,Setup> getExtraDataCodec() { return Setup.CODEC; }
            @Override public AbstractContainerMenu createMenu(int id,Inventory inv,Player player) {
                return new WorkbenchMenu(id,inv,tile,tile.getBlockPos());
            }
        });
    }

    static void equip(DeviceEntity tile, ItemStack placed) {
        if (placed.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getBooleanOr("PLACED",false)) return;
        if (tile.getItem(27).isEmpty()) tile.setItem(27,new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("ic2:forge_hammer"))));
        if (tile.getItem(29).isEmpty()) tile.setItem(29,new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("ic2:cutter"))));
    }

    static void markPlaced(ItemStack stack) {
        CustomData.update(DataComponents.CUSTOM_DATA,stack,tag -> tag.putBoolean("PLACED",true));
    }

    private static boolean tool(int slot, ItemStack item) {
        return BuiltInRegistries.ITEM.getKey(item.getItem()).toString().equals(slot == 27 ? "ic2:forge_hammer" : "ic2:cutter");
    }

    static boolean accepts(Container bench, Level level, int slot, ItemStack item) {
        if (item.isEmpty() || slot < 0 || slot >= SIZE) return false;
        if (slot < 27) return true;
        if (slot == 27 || slot == 29) return tool(slot,item);
        ItemStack tool = bench.getItem(slot-1);
        if (!tool(slot-1,tool)) return false;
        if (!(level instanceof ServerLevel server)) return true;
        var input = CraftingInput.of(2,1,List.of(tool.copy(),item.copy()));
        return server.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING,input,server).isPresent();
    }

    WorkbenchMenu(int id, Inventory player, Container bench, BlockPos pos) {
        this(id,player,bench,new Setup(pos,new byte[0],new byte[0]));
    }

    private WorkbenchMenu(int id,Inventory player,Container bench,Setup setup) {
        super(type.get(),id);
        owner = player.player;
        this.bench = bench;
        this.pos = setup.pos();
        hammerInputs=BitSet.valueOf(setup.hammer());
        cutterInputs=BitSet.valueOf(setup.cutter());
        bench.startOpen(owner);
        addStandardInventorySlots(player,8,146);
        grids = new Grid[]{new Grid(18,3,3),new Grid(27,2,1),new Grid(29,2,1)};
        result(grids[0],124,61);
        for (int i=0; i<9; i++) input(18+i,30+18*(i%3),43+18*(i/3));
        for (int i=0; i<18; i++) input(i,8+18*(i%9),106+18*(i/9));
        for (int i=0; i<2; i++) {
            input(27+2*i,7+84*i,17);
            input(28+2*i,25+84*i,17);
            result(grids[i+1],69+84*i,17);
        }
        refresh();
    }

    private void input(int slot,int x,int y) {
        addSlot(new Slot(bench,slot,x,y,Slot.Section.CONTAINER) {
            @Override public boolean mayPlace(ItemStack stack) {
                if (!accepts(bench,owner.level(),slot,stack)) return false;
                if (!owner.level().isClientSide() || slot!=28 && slot!=30) return true;
                return (slot==28 ? hammerInputs : cutterInputs).get(BuiltInRegistries.ITEM.getId(stack.getItem()));
            }
            @Override public int getMaxStackSize() { return Math.min(64,super.getMaxStackSize()); }
            @Override public int getMaxStackSize(ItemStack stack) { return Math.min(getMaxStackSize(),super.getMaxStackSize(stack)); }
        });
    }

    private void result(Grid grid,int x,int y) {
        addSlot(new ResultSlot(owner,grid,grid.result,0,x,y) {
            @Override public int getMaxStackSize() { return Math.min(64,super.getMaxStackSize()); }
            @Override public int getMaxStackSize(ItemStack stack) { return Math.min(getMaxStackSize(),super.getMaxStackSize(stack)); }
            @Override public boolean mayPickup(Player player) {
                if (!editable(player)) return false;
                if (getItem().isEmpty()) return true;
                var old = getItem().copy();
                grid.update();
                return !old.isEmpty() && ItemStack.matches(old,getItem());
            }
            @Override public void onTake(Player player,ItemStack stack) {
                // Vanilla consumes from the physical grid, including tool damage and positioned remainders.
                if (grid.start == 18 && !player.level().isClientSide()) refill();
                super.onTake(player,stack);
                bench.setChanged();
                grid.update();
            }
        });
    }

    private final class Grid implements CraftingContainer {
        private final int start, width, height;
        private final ResultContainer result = new ResultContainer();

        Grid(int start,int width,int height) { this.start=start; this.width=width; this.height=height; }

        void update() {
            if (!(owner instanceof ServerPlayer player) || !(owner.level() instanceof ServerLevel server)) return;
            ItemStack product = ItemStack.EMPTY;
            if (!isEmpty() && (start == 18 || tool(start,getItem(0)) && !getItem(1).isEmpty())) {
                var input = asCraftInput();
                var recipe = server.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING,input,server);
                if (recipe.isPresent() && result.setRecipeUsed(player,recipe.get())) {
                    var made = recipe.get().value().assemble(input);
                    if (made.isItemEnabled(server.enabledFeatures())) product = made;
                }
            }
            result.setItem(0,product);
        }

        @Override public int getWidth() { return width; }
        @Override public int getHeight() { return height; }
        @Override public int getContainerSize() { return width*height; }
        @Override public List<ItemStack> getItems() { return IntStream.range(0,getContainerSize()).mapToObj(this::getItem).toList(); }
        @Override public ItemStack getItem(int i) { return bench.getItem(start+i); }
        @Override public void setItem(int i,ItemStack item) { bench.setItem(start+i,item); }
        @Override public ItemStack removeItem(int i,int amount) { return bench.removeItem(start+i,amount); }
        @Override public ItemStack removeItemNoUpdate(int i) { return bench.removeItemNoUpdate(start+i); }
        @Override public boolean stillValid(Player player) { return bench.stillValid(player); }
        @Override public boolean isEmpty() {
            for (int i=0; i<getContainerSize(); i++) if (!getItem(i).isEmpty()) return false;
            return true;
        }
        @Override public void setChanged() { bench.setChanged(); }
        @Override public void clearContent() { for (int i=0; i<getContainerSize(); i++) setItem(i,ItemStack.EMPTY); }
        @Override public void fillStackedContents(StackedItemContents contents) {
            for (var stack : getItems()) contents.accountStack(stack);
        }
    }

    private void refresh() { for (Grid grid : grids) grid.update(); }
    @Override public void broadcastChanges() { refresh(); super.broadcastChanges(); }
    @Override public boolean stillValid(Player player) { return bench.stillValid(player); }
    @Override public void removed(Player player) { super.removed(player); bench.stopOpen(player); }
    private boolean editable(Player player) { return player.containerMenu == this && !player.isSpectator() && stillValid(player); }

    @Override public boolean canTakeItemForPickAll(ItemStack stack,Slot slot) {
        return !(slot instanceof ResultSlot) && super.canTakeItemForPickAll(stack,slot);
    }

    @Override public void clicked(int index,int button,ContainerInput action,Player player) {
        if (!editable(player)) return;
        if (index >= 0 && index < slots.size() && slots.get(index) instanceof ResultSlot) {
            var previous = slots.get(index).getItem().copy();
            refresh();
            // Another user may have changed the recipe or already taken the last product.
            if (!ItemStack.matches(previous,slots.get(index).getItem())) {
                broadcastChanges();
                return;
            }
        }
        super.clicked(index,button,action,player);
        refresh();
    }

    /** Top up only occupied, component-identical grid cells. Empty cells do not change the recipe. */
    private void distribute(ItemStack input) {
        if (input.isEmpty() || input.getMaxStackSize() <= 1) return;
        int matches = 0, total = 0;
        for (int i=18; i<27; i++) {
            var item = bench.getItem(i);
            if (ItemStack.isSameItemSameComponents(item,input)) {
                matches++;
                total += item.getCount();
            }
        }
        if (matches == 0) return;
        int moved = Math.min(input.getCount(),matches*input.getMaxStackSize()-total);
        if (moved <= 0) return;
        total += moved;
        int spare = total % matches;
        for (int i=18; i<27; i++) if (ItemStack.isSameItemSameComponents(bench.getItem(i),input))
            bench.setItem(i,input.copyWithCount(total/matches + (spare-- > 0 ? 1 : 0)));
        input.shrink(moved);
    }

    private void refill() {
        for (int i=0; i<18; i++) {
            var existing = bench.getItem(i);
            if (existing.isEmpty()) continue;
            var left = existing.copy();
            distribute(left);
            if (existing.getCount() != left.getCount()) bench.setItem(i,left.isEmpty() ? ItemStack.EMPTY : left);
        }
    }

    private void clearGrid() {
        for (int i=18; i<27; i++) {
            var left = bench.getItem(i).copy();
            if (left.isEmpty()) continue;
            moveItemStackTo(left,BUFFER,BUFFER_END,false);
            if (!left.isEmpty()) moveItemStackTo(left,0,36,false);
            bench.setItem(i,left.isEmpty() ? ItemStack.EMPTY : left);
        }
        bench.setChanged();
        broadcastChanges();
    }

    /** Never partly transfer a recipe result. A full inventory leaves the ingredients untouched. */
    private boolean fitsWholeResult(ItemStack stack) {
        int need = stack.getCount();
        for (int i=0; i<BUFFER_END; i++) {
            if (i>=36 && i<BUFFER) continue;
            Slot target = slots.get(i);
            var current = target.getItem();
            if (!target.mayPlace(stack) || !current.isEmpty() && !ItemStack.isSameItemSameComponents(current,stack)) continue;
            need -= Math.max(0,target.getMaxStackSize(stack)-current.getCount());
            if (need <= 0) return true;
        }
        return false;
    }

    @Override public ItemStack quickMoveStack(Player player,int index) {
        if (!editable(player) || index<0 || index>=slots.size()) return ItemStack.EMPTY;
        Slot source = slots.get(index);
        if (!source.hasItem() || !source.mayPickup(player)) return ItemStack.EMPTY;
        var original = source.getItem().copy();
        var left = original.copy();
        if (index < 36) {
            distribute(left);
            for (int i : new int[]{64,67,65,68}) {
                if (!left.isEmpty() && slots.get(i).mayPlace(left)) slots.get(i).safeInsert(left);
            }
            if (!left.isEmpty()) moveItemStackTo(left,BUFFER,BUFFER_END,false);
        } else {
            if (source instanceof ResultSlot && !fitsWholeResult(left)) return ItemStack.EMPTY;
            if (index < BUFFER || index >= BUFFER_END) moveItemStackTo(left,BUFFER,BUFFER_END,true);
            if (!left.isEmpty()) moveItemStackTo(left,0,36,true);
        }
        int moved = original.getCount()-left.getCount();
        if (moved <= 0) return ItemStack.EMPTY;
        if (source instanceof ResultSlot) {
            source.onQuickCraft(left,original);
            source.set(ItemStack.EMPTY);
        } else source.setByPlayer(left.isEmpty() ? ItemStack.EMPTY : left,original);
        source.onTake(player,original.copyWithCount(moved));
        refresh();
        return original;
    }

    public ItemStack neighbor(int index) {
        var level = owner.level();
        if (index<0 || index>=6) return ItemStack.EMPTY;
        var target = pos.relative(Direction.values()[index]);
        if (!level.isLoaded(target) || !(level.getBlockEntity(target) instanceof MenuProvider)) return ItemStack.EMPTY;
        var block = level.getBlockState(target).getBlock();
        if (!BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("ic2")) return ItemStack.EMPTY;
        return new ItemStack(block);
    }

    @Override public boolean clickMenuButton(Player player,int button) {
        if (!(player instanceof ServerPlayer server) || !editable(player)) return false;
        if (button == CLEAR) { clearGrid(); return true; }
        if (neighbor(button).isEmpty()) return false;
        Direction side = Direction.values()[button];
        var target = pos.relative(side);
        var level = server.level();
        if (!server.isWithinBlockInteractionRange(target,1) || !level.mayInteract(player,target)
                || level.getBlockEntity(target) instanceof DeviceEntity tile && !tile.permits(player)) return false;
        var hit = new BlockHitResult(Vec3.atCenterOf(target),side.getOpposite(),target,false);
        return level.getBlockState(target).useWithoutItem(level,player,hit).consumesAction();
    }
}
