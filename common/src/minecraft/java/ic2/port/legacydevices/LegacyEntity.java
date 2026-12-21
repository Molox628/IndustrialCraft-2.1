package ic2.port.legacydevices;

import ic2.api.energy.EnergyNode;
import ic2.port.EnergyNetwork;
import ic2.port.IndustrialInventory;
import ic2.port.config.ExperimentalConfig;
import ic2.port.energy.EnergizedItem;
import ic2.port.matter.MatterLayout;
import ic2.port.matter.MatterMenu;
import net.minecraft.core.registries.BuiltInRegistries;
import ic2.port.transport.Upgrades;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import static ic2.port.legacydevices.LegacyContent.Kind.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/** Grid indices from the original 26.4 saves. Holograms are stored separately in the pattern mask. */
final class LegacyEntity extends IndustrialInventory implements EnergyNode, MatterMenu.Source {
    private static final int[] GRID = {0,1,2,9,10,11,18,19,20};
    private final LegacyContent.Kind kind;
    private final int capacity, required, baseTier, output;
    private int eu, scrap, consumed, progress, pattern;
    private boolean paused;

    LegacyEntity(BlockPos pos, BlockState state) {
        super(LegacyContent.type.get(), pos, state, kind(state) == BENCH ? 3 : 1);
        kind = kind(state);
        float cost = 1000000F * (float) ExperimentalConfig.number("balance/uuEnergyFactor", 1);
        required = Math.max(1, (int) cost);
        capacity = switch (kind) {
            case FABRICATOR -> Math.max(1, Math.round(cost));
            case BENCH -> SolidMatter.BENCH_CAPACITY;
            case TERMINAL -> 0;
        };
        baseTier = kind == FABRICATOR ? Math.clamp((int) ExperimentalConfig.number("balance/massFabricatorTier", 3), 1, 14) : 1;
        output = kind == BENCH ? 13 : 1;
    }

    private static LegacyContent.Kind kind(BlockState state) { return ((LegacyContent.DeviceBlock)state.getBlock()).kind; }

    @Override public boolean canPlaceItem(int slot, ItemStack item) {
        if (kind == TERMINAL) return slot == 0 && key(item).equals("ic2:remote_interface_upgrade");
        return MatterMenu.accepts(kind.name,slot,item,sinkTier(),pattern);
    }

    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack item, Direction face) {
        if (kind == TERMINAL || slot >= 5 && slot <= 8) return false;
        if (kind == BENCH && slot != 3 && pattern == 0) return false;
        return canPlaceItem(slot, item);
    }

    @Override public boolean canTakeItemThroughFace(int slot, ItemStack item, Direction face) {
        if (kind == TERMINAL) return false;
        if (kind == BENCH) for (int i=0; i<9; i++) if (slot == MatterLayout.returned(i)) return true;
        return slot == output || slot == 3 && EnergizedItem.complete(item, sinkTier(), true);
    }

    @Override public int sinkTier() {
        if (kind == TERMINAL) return -1;
        int tier = baseTier;
        for (int i = 5; i <= 8; i++)
            if (key(getItem(i)).equals("ic2:transformer_upgrade")) tier += getItem(i).getCount();
        return Math.min(14, tier);
    }

    @Override public int demandedEu() { return paused ? 0 : capacity - eu; }
    @Override public void insertEu(int amount) {
        if (amount < 0 || amount > demandedEu()) throw new IllegalArgumentException("Invalid EU transfer");
        eu += amount;
        setChanged();
    }

    @Override public boolean onOverload(int tier) {
        if (kind != FABRICATOR || !(level instanceof ServerLevel server)) return false;
        server.removeBlock(worldPosition, false);
        ic2.port.explosion.Explosions.overload(server,worldPosition,15);
        return true;
    }

    static void tick(Level level, BlockPos pos, BlockState state, LegacyEntity device) {
        if (!(level instanceof ServerLevel)) return;
        device.paused = device.kind == FABRICATOR && EnergyNetwork.signal(level, pos, device, 5, 9);
        EnergyNetwork.enqueue(level, pos, device);
        int supplied = ic2.port.energy.StorageSlots.discharge(device.getItem(3), device.sinkTier(), device.demandedEu());
        if (supplied > 0) device.insertEu(supplied);
        if (device.kind == FABRICATOR) device.moveItems();
        boolean active = device.kind == FABRICATOR ? device.fabricate() : device.assemble();
        if (device.kind == BENCH) device.moveItems();
        if (state.getValue(LIT) != active) level.setBlock(pos, state.setValue(LIT, active), Block.UPDATE_CLIENTS);
    }

    private void moveItems() {
        for (int slot = 5; slot <= 8; slot++) Upgrades.operate(level, worldPosition, this, slot);
    }

    private boolean fabricate() {
        if (paused || eu == 0) return false;
        var matter = stack(SolidMatter.MATTER, 1);
        var result = SolidMatter.advance(eu, capacity, required, scrap, consumed, sinkTier(), paused,
                canPlaceItem(0, getItem(0)) ? key(getItem(0)) : "", fits(output, matter));
        boolean changed = scrap != result.scrap() || consumed != result.consumed();
        scrap = result.scrap();
        consumed = result.consumed();
        if (result.takeInput()) removeItem(0, 1);
        if (result.produced()) {
            eu -= capacity;
            add(output, matter);
        }
        if (changed) setChanged();
        return result.active();
    }

    private int gridMask() {
        int mask = 0;
        for (int i = 0; i < GRID.length; i++) {
            var stack = getItem(GRID[i]);
            if (stack.isEmpty()) continue;
            if (!canPlaceItem(GRID[i], stack)) return -1;
            mask |= 1 << i;
        }
        return mask;
    }

    @Override public boolean stencil(int index, boolean present) {
        if (kind != BENCH || index < 0 || index >= 9) return false;
        int next = present ? pattern | (1 << index) : pattern & ~(1 << index);
        if (next == pattern) return false;
        pattern = next;
        progress = 0;
        setChanged();
        return true;
    }

    /** The original batch crafter balances identical ingredients across its stored stencil. */
    private void balance() {
        int total = 0;
        for (int slot : GRID) total += getItem(slot).getCount();
        int size = Integer.bitCount(pattern);
        int spare = total % size;
        for (int i = 0; i < GRID.length; i++) {
            if ((pattern & (1 << i)) == 0) continue;
            int count = total / size + (spare-- > 0 ? 1 : 0);
            if (getItem(GRID[i]).getCount() != count)
                setItem(GRID[i], count == 0 ? ItemStack.EMPTY : stack(SolidMatter.MATTER, count));
        }
    }

    private boolean assemble() {
        int mask = gridMask();
        if (pattern != 0 && mask >= 0 && mask != 0) {
            balance();
            mask = gridMask();
        }
        var recipe = SolidMatter.product(pattern);
        if (recipe == null) {
            if (progress != 0) { progress = 0; setChanged(); }
            return false;
        }
        if (mask != pattern || eu < SolidMatter.PER_TICK) return false;
        var product = stack(recipe.id(), recipe.count());
        if (!fits(output, product)) return false;
        eu -= SolidMatter.PER_TICK;
        if (++progress >= SolidMatter.DURATION) {
            for (int i = 0; i < GRID.length; i++)
                if ((mask & (1 << i)) != 0) removeItem(GRID[i], 1);
            add(output, product);
            progress = 0;
        }
        setChanged();
        return true;
    }

    int signal() {
        if (kind == BENCH) return progress * 15 / SolidMatter.DURATION;
        if (kind == TERMINAL) return 0;
        var input = getItem(0);
        return input.isEmpty() ? (scrap > 0 ? 1 : 0) : 1 + input.getCount() * 14 / input.getMaxStackSize();
    }

    int range() {
        // ItemUpgradeModule.getRangeAmplification doubles once per equipped slot.
        return canPlaceItem(0, getItem(0)) ? 1024 : 512;
    }

    Component status() {
        String text = switch (kind) {
            case FABRICATOR -> eu + "/" + capacity + " EU · " + consumed + "/" + required + " · " + scrap / 10;
            case BENCH -> eu + "/" + capacity + " EU · " + progress + "/40 t" + (pattern == 0 ? "" : " 🔒");
            case TERMINAL -> "↔ " + range();
        };
        return getDefaultName().copy().append(" · " + text);
    }

    @Override public String panel() { return kind.name; }

    @Override public int field(MatterLayout.Field field) {
        return switch (field) {
            case EU -> eu;
            case CAPACITY -> capacity;
            case TIER -> sinkTier();
            case SCRAP -> scrap/10;
            case PROGRESS -> kind == BENCH ? progress : consumed;
            case TARGET -> kind == BENCH ? SolidMatter.DURATION : required;
            case MASK -> pattern;
            case ITEM, COUNT -> {
                var recipe = SolidMatter.product(pattern);
                if (kind != BENCH || recipe == null) yield 0;
                yield field == MatterLayout.Field.COUNT ? recipe.count()
                        : BuiltInRegistries.ITEM.getId(stack(recipe.id(),1).getItem());
            }
            default -> 0;
        };
    }

    @Override protected AbstractContainerMenu createMenu(int id, Inventory player) {
        return kind == TERMINAL ? new TerminalMenu(id, player, this) : new MatterMenu(id,player,this);
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        if (kind == TERMINAL) { out.putInt("range", range()); return; }
        out.putInt("eu", eu);
        if (kind == FABRICATOR) {
            out.putInt("scrap", scrap);
            out.putInt("consumedScrap", consumed);
        } else {
            out.putInt("progress", progress);
            out.putInt("pattern", pattern);
            out.putBoolean("stencil", true);
        }
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        eu = Math.clamp(in.getIntOr("eu", 0), 0, capacity);
        scrap = Math.clamp(in.getIntOr("scrap", 0), 0, SolidMatter.MAX_SCRAP);
        consumed = Math.clamp(in.getIntOr("consumedScrap", 0), 0, eu);
        progress = Math.clamp(in.getIntOr("progress", 0), 0, SolidMatter.DURATION - 1);
        pattern = in.getIntOr("pattern", 0);
        if (pattern < 0 || pattern > 511) pattern = 0;
        if (kind == BENCH && pattern == 0 && !in.getBooleanOr("stencil",false)) {
            // Before the hologram UI, 26.4 could save recipes directly in the physical grid.
            int occupied = 0;
            for (int i=0; i<GRID.length; i++) if (!getItem(GRID[i]).isEmpty()) occupied |= 1 << i;
            if (SolidMatter.product(occupied) != null) pattern = occupied;
        }
    }
}
