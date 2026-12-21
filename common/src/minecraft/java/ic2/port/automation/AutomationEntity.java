package ic2.port.automation;

import ic2.api.energy.EnergyNode;
import ic2.api.transport.FluidPort;
import ic2.port.EnergyNetwork;
import ic2.port.IndustrialInventory;
import ic2.port.energy.StorageSlots;
import ic2.port.transport.FluidSlots;
import ic2.port.transport.Reservoir;
import ic2.port.transport.NativeTank;
import ic2.port.transport.ExternalTank;
import ic2.port.transport.TransportContent;
import ic2.port.transport.Upgrades;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import ic2.port.transport.ItemNeighbors;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import static ic2.port.automation.Automation.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** Physical stock, virtual recipe/filter samples and legacy withdrawals are disjoint inventories. */
final class AutomationEntity extends IndustrialInventory implements EnergyNode, FluidPort, NativeTank.Owner {
    static final List<String> UPGRADES = List.of("ic2:overclocker_upgrade","ic2:transformer_upgrade",
            "ic2:energy_storage_upgrade","ic2:ejector_upgrade","ic2:pulling_upgrade",
            "ic2:advanced_ejector_upgrade","ic2:advanced_pulling_upgrade");
    final Automation kind;
    final SimpleContainer samples;
    final Priority priority = new Priority();
    final BatchCraft batch;
    final Reservoir tank;
    private final NativeTank nativeTank;
    private final int[] retired;
    private boolean captureLegacy;
    boolean disabled, mode;
    int eu, progress, rate;
    private int tick;
    Rates rates;
    Direction fallback = Direction.DOWN;
    String previous = "";

    AutomationEntity(BlockPos pos, BlockState state) {
        super(AutomationContent.type.get(),pos,state,kind(state).rows);
        kind = kind(state);
        rates = kind.rates(0,0,0);
        tank = kind.tank == 0 ? null : new Reservoir(kind.tank);
        nativeTank = tank == null ? null : new NativeTank(this,tank,this::acceptsFluid,side -> false,id -> true);
        samples = new SimpleContainer(kind.sampleCount());
        retired = AutomationLayout.retired(kind);
        batch = kind == BATCH_CRAFTER ? new BatchCraft(this) : null;
    }

    private static Automation kind(BlockState state) { return ((AutomationContent.AutomationBlock)state.getBlock()).kind; }
    Direction face() { return getBlockState().getValue(FACING); }
    boolean acceptsFluid(Direction side) {
        return !disabled && side != null && kind.acceptsFluid(side.get3DDataValue(),face().get3DDataValue(),mode);
    }
    boolean hasRetired() {
        for (int slot : retired) if (!getItem(slot).isEmpty()) return true;
        return false;
    }

    @Override protected AbstractContainerMenu createMenu(int id, Inventory inventory) {
        return AutomationMenu.server(id,inventory,this,false);
    }

    boolean configure(int button) {
        if (disabled || button < 0) return false;
        switch (kind) {
            case WEIGHTED_ITEM_DISTRIBUTOR, WEIGHTED_FLUID_DISTRIBUTOR -> {
                if (button >= 30 || !priority.click(button/6,AutomationLayout.side(button%6),face().get3DDataValue()))
                    return false;
            }
            case SORTING_MACHINE -> {
                if (button >= 6) return false;
                fallback = Direction.from3DDataValue(button);
            }
            case FLUID_DISTRIBUTOR -> {
                if (button != 0) return false;
                mode = !mode;
                ExternalTank.changed(level,worldPosition);
            }
            case FLUID_REGULATOR -> {
                if (button >= 10) return false;
                if (button >= 8) mode = button == 8;
                else rate = Math.clamp(rate + AutomationLayout.rateDelta(button),0,1000);
            }
            default -> { return false; }
        }
        setChanged();
        return true;
    }

    void editSample(int index, ItemStack cursor, boolean right) {
        if (disabled || index < 0 || index >= samples.getContainerSize()) return;
        var old = samples.getItem(index);
        boolean same = Upgrades.sortingMatch(old,cursor);
        int max = kind == BATCH_CRAFTER ? 1 : Math.min(64,cursor.getMaxStackSize());
        int count = AutomationLayout.sampleCount(old.getCount(),cursor.getCount(),same,max,right);
        var source = cursor.isEmpty() || same ? old : cursor;
        samples.setItem(index,count == 0 ? ItemStack.EMPTY : source.copyWithCount(count));
        captureLegacy = false;
        if (batch != null) {
            mode = !samples.isEmpty();
            batch.invalidate();
        }
        setChanged();
    }

    private Rates calculateRates() {
        if (kind != BATCH_CRAFTER && kind != SORTING_MACHINE) return kind.rates(0,0,0);
        int speed = 0, voltage = 0, storage = 0;
        for (int i = kind.battery()+1; i < (kind == SORTING_MACHINE ? 57 : 40); i++) {
            ItemStack item = getItem(i);
            switch (key(item)) {
                case "ic2:overclocker_upgrade" -> speed += item.getCount();
                case "ic2:transformer_upgrade" -> voltage += item.getCount();
                case "ic2:energy_storage_upgrade" -> storage += item.getCount();
            }
        }
        return kind.rates(speed,voltage,storage);
    }

    void refreshRates() {
        if (kind != BATCH_CRAFTER && kind != SORTING_MACHINE) return;
        Rates next = calculateRates();
        if (next.equals(rates)) return;
        progress = next.rescale(progress,rates.duration());
        eu = Math.min(eu,next.capacity());
        rates = next;
        setChanged();
    }

    private int batteryTier() { return kind == SORTING_MACHINE ? kind.tier : rates.tier(); }
    @Override public int sinkTier() { return rates.tier(); }
    @Override public int demandedEu() { return disabled ? 0 : Math.max(0,rates.capacity() - eu); }
    @Override public void insertEu(int amount) {
        if (amount < 0 || amount > demandedEu()) throw new IllegalArgumentException("Invalid EU input");
        eu += amount;
        setChanged();
    }
    @Override public String fluidId() { return tank == null || disabled ? "" : tank.fluidId(); }
    @Override public boolean hasFluidPort() { return tank != null; }
    @Override public NativeTank nativeTank() { return nativeTank; }
    @Override public long fill(String id, long amount, boolean simulate) {
        if (disabled || nativeTank == null || !nativeTank.directAccess()) return 0;
        long moved = tank.fill(id, amount, simulate);
        if (!simulate && moved > 0) setChanged();
        return moved;
    }

    /** The distribution order and the regulator's rate cannot be bypassed by an adjacent extraction pump. */
    @Override public long drain(String id, long amount, boolean simulate) { return 0; }

    static boolean accepts(Automation kind, int slot, ItemStack stack, int tier, String fluid) {
        if (slot < 0 || stack.isEmpty()) return false;
        if (slot == kind.battery())
            return !(kind == SORTING_MACHINE && stack.is(Items.REDSTONE)) && StorageSlots.accepts(1,stack,tier);
        String id = key(stack);
        return switch (kind) {
            case BATCH_CRAFTER -> slot < 9 || slot >= 36 && slot < 40 && UPGRADES.contains(id);
            case SORTING_MACHINE -> slot < 11 || slot >= 54 && slot < 57 && id.equals("ic2:transformer_upgrade");
            case WEIGHTED_ITEM_DISTRIBUTOR -> slot < 9;
            case FLUID_REGULATOR -> slot == 0 && FluidSlots.accepts(stack, false, fluid);
            case FLUID_DISTRIBUTOR, WEIGHTED_FLUID_DISTRIBUTOR ->
                    slot == 2 && FluidSlots.accepts(stack, true, fluid);
        };
    }

    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        if (disabled || !accepts(kind,slot,stack,batteryTier(),fluidId())) return false;
        return batch == null || slot >= 9 || level instanceof ServerLevel server && batch.accepts(server,slot,stack);
    }

    @Override public int[] getSlotsForFace(Direction side) {
        if (disabled) return new int[0];
        return switch (kind) {
            case BATCH_CRAFTER -> IntStream.range(0,19).toArray();
            case SORTING_MACHINE -> IntStream.range(0,11).toArray();
            case WEIGHTED_ITEM_DISTRIBUTOR -> IntStream.range(0,9).toArray();
            case FLUID_REGULATOR -> new int[]{0,1};
            case FLUID_DISTRIBUTOR, WEIGHTED_FLUID_DISTRIBUTOR -> new int[]{2,3};
        };
    }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
        return slot >= 0 && slot < 11 && canPlaceItem(slot,stack) && slot != kind.battery();
    }

    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        if (disabled) return false;
        return switch (kind) {
            case BATCH_CRAFTER -> {
                if (slot < 9 || slot > 18) yield false;
                if (side.getAxis().isHorizontal()) yield slot == 18 || getItem(18).isEmpty();
                if (slot < 18) yield true;
                boolean hasReturns = false;
                for (int i = 9; i < 18; i++) if (!getItem(i).isEmpty()) { hasReturns = true; break; }
                yield !hasReturns;
            }
            case SORTING_MACHINE -> slot >= 0 && slot < 11;
            case WEIGHTED_ITEM_DISTRIBUTOR -> false;
            case FLUID_REGULATOR -> slot == 1;
            case FLUID_DISTRIBUTOR, WEIGHTED_FLUID_DISTRIBUTOR -> slot == 3;
        };
    }

    int signal() {
        if (batch != null) return 15 * progress / rates.duration();
        int used = 0, slots = 0;
        for (int index : getSlotsForFace(Direction.DOWN)) {
            ItemStack stack = getItem(index);
            slots++;
            if (!stack.isEmpty()) used += Math.min(64,stack.getCount() * 64 / stack.getMaxStackSize());
        }
        return used == 0 ? 0 : 1 + 14 * used / (64 * slots);
    }

    static void tick(Level level, BlockPos pos, BlockState state, AutomationEntity unit) {
        if (unit.disabled || !(level instanceof ServerLevel server) || unit.nativeTank != null && unit.nativeTank.pending()) return;
        if (unit.captureLegacy) unit.capture();
        if (unit.kind.weighted()) {
            int face = unit.face().get3DDataValue();
            if (unit.priority.contains(face)) {
                unit.priority.exclude(face);
                unit.setChanged();
            }
        }
        if (unit.kind.capacity > 0) {
            unit.refreshRates();
            var battery = unit.getItem(unit.kind.battery());
            if (!(unit.kind == SORTING_MACHINE && battery.is(Items.REDSTONE))) {
                int supplied = StorageSlots.discharge(battery,unit.batteryTier(),unit.demandedEu());
                if (supplied > 0) unit.insertEu(supplied);
            }
            EnergyNetwork.enqueue(level,pos,unit);
        }
        boolean lit = switch (unit.kind) {
            case BATCH_CRAFTER -> {
                boolean active = unit.batch.tick(server);
                for (int i = 36; i < 40; i++) Upgrades.operate(level,pos,unit,i);
                if (active) unit.setChanged();
                yield active;
            }
            case SORTING_MACHINE -> {
                unit.sort(server);
                yield false;
            }
            case WEIGHTED_ITEM_DISTRIBUTOR -> {
                unit.route(server);
                yield false;
            }
            default -> unit.liquid(server,state.getValue(LIT));
        };
        unit.tick = (unit.tick + 1) % 20;
        if (state.getValue(LIT) != lit) level.setBlock(pos,state.setValue(LIT,lit),Block.UPDATE_CLIENTS);
    }

    void store(int slot, ItemStack stack) { add(slot,stack); }
    private BlockEntity neighbor(ServerLevel level, Direction side) {
        BlockPos pos = getBlockPos().relative(side);
        if (!level.isInWorldBounds(pos) || level.getChunkSource().getChunkNow(pos.getX() >> 4,pos.getZ() >> 4) == null)
            return null;
        return level.getBlockEntity(pos);
    }

    int connections() {
        if (kind != SORTING_MACHINE || !(level instanceof ServerLevel server)) return 0;
        int mask = 0;
        for (var side : Direction.values()) if (ItemNeighbors.connected(server,getBlockPos(),side))
            mask |= 1 << side.get3DDataValue();
        return mask;
    }

    private int push(ServerLevel level,int slot,Direction side,int amount,boolean fullBatch) {
        return ItemNeighbors.dispatch(level,getBlockPos(),side,this,slot,amount,fullBatch);
    }

    private void sort(ServerLevel level) {
        int before = eu;
        List<Direction> neighbors = null;
        for (int slot = 0; slot < 11 && eu >= SORT_COST; slot++) {
            var item = getItem(slot);
            if (item.isEmpty()) continue;
            boolean filtered = false;
            if (neighbors == null) neighbors = ItemNeighbors.order(level, getBlockPos());
            for (Direction side : neighbors) {
                if (getItem(slot).isEmpty() || eu < SORT_COST) break;
                for (int i = 0; i < 7; i++) {
                    var filter = samples.getItem(7*side.get3DDataValue()+i);
                    if (!Upgrades.sortingMatch(item,filter)) continue;
                    filtered = true;
                    int count = filter.getCount();
                    if (side == fallback || count > getItem(slot).getCount() || eu < SORT_COST * count) continue;
                    eu -= SORT_COST * push(level,slot,side,count,true);
                    break;
                }
            }
            if (!filtered) eu -= SORT_COST * push(level,slot,fallback,1,true);
        }
        if (eu != before) setChanged();
    }

    private void route(ServerLevel level) {
        for (int id : priority.order()) {
            var side = Direction.from3DDataValue(id);
            for (int i = 0; i < 9; i++) {
                int count = getItem(i).getCount();
                if (count > 0) push(level,i,side,count,false);
            }
        }
    }

    private void cells() {
        // Legacy saves may still contain a complementary input/output pair. Finish it once and expose the returns.
        FluidSlots.process(this,0,false,tank);
        FluidSlots.process(this,2,true,tank);
    }

    private Reservoir.Outlet outlet(ServerLevel level, Direction side) {
        var neighbor = neighbor(level,side);
        if (neighbor instanceof FluidPort port)
            return TransportContent.open(port,side.getOpposite()) ? tank.outlet(port) : null;
        return neighbor == null ? null : ExternalTank.outlet(this,tank,side);
    }

    private boolean liquid(ServerLevel level, boolean lit) {
        cells();
        if (kind == FLUID_REGULATOR) {
            if (tick != 0 && !mode) return lit;
            if (tank.amount() == 0 || rate == 0 || eu < TRANSFER_COST) return false;
            var port = outlet(level,face());
            if (port == null || regulate(port,rate,eu,tick,mode) == 0) return false;
            eu -= TRANSFER_COST;
            setChanged();
            return true;
        }
        if (tank.amount() > 0) {
            var targets = new ArrayList<Reservoir.Outlet>();
            if (kind == WEIGHTED_FLUID_DISTRIBUTOR) {
                for (int id : priority.order()) {
                    var port = outlet(level,Direction.from3DDataValue(id));
                    if (port != null) targets.add(port);
                }
            } else {
                for (Direction side : Direction.values()) {
                    if ((side == face()) != mode) continue;
                    var port = outlet(level,side);
                    if (port != null) targets.add(port);
                }
            }
            if (distributeTo(tank,targets,kind == WEIGHTED_FLUID_DISTRIBUTOR) > 0) setChanged();
        }
        return kind == FLUID_DISTRIBUTOR && mode;
    }

    /** Convert old real sorter filters and unlocked crafter inputs into non-owning samples exactly once. */
    private void capture() {
        captureLegacy = false;
        for (int i = 0; i < kind.sampleCount(); i++) {
            var physical = getItem(kind == SORTING_MACHINE ? i+11 : i);
            if (!physical.isEmpty()) samples.setItem(i,kind == SORTING_MACHINE ? physical.copy() : physical.copyWithCount(1));
        }
        if (batch != null) {
            batch.invalidate();
            mode = !samples.isEmpty();
        }
        setChanged();
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("ic2AutomationVersion",1);
        out.putString("ic2Unit",kind.name());
        out.putInt("ic2Energy",eu);
        out.putInt("ic2Progress",progress);
        out.putInt("ic2Clock",tick);
        out.putBoolean("ic2Mode",mode);
        out.putInt("ic2Rate",rate);
        out.putInt("ic2Default",fallback.get3DDataValue());
        out.putIntArray("ic2Priority",priority.order());
        if (tank != null) {
            out.putString("ic2FluidId",nativeTank.savedFluidId());
            out.putInt("ic2Amount",nativeTank.savedAmount());
        }
        if (kind.sampleCount() != 0) {
            if (captureLegacy) out.putBoolean("ic2Capture",true);
            ContainerHelper.saveAllItems(out.child("ic2Ghosts"),samples.getItems());
        }
        if (batch != null) {
            out.putString("ic2Recipe",previous);
            out.putInt("ic2Duration",rates.duration());
            for (int i = 0; i < 9; i++) out.putString("ic2Pattern"+i,key(samples.getItem(i)));
        }
        if (disabled) out.putBoolean("ic2Disabled",true);
    }

    private void loadSamples(ValueInput in) {
        if (kind.sampleCount() == 0) return;
        samples.clearContent();
        captureLegacy = false;
        if (in.getIntOr("ic2AutomationVersion",0) != 0 || in.child("ic2Ghosts").isPresent()) {
            ContainerHelper.loadAllItems(in.childOrEmpty("ic2Ghosts"),samples.getItems());
            captureLegacy = in.getBooleanOr("ic2Capture",false) && samples.isEmpty();
            if (batch != null) for (var sample : samples.getItems()) if (!sample.isEmpty()) sample.setCount(1);
        } else if (batch != null && mode) {
            for (int i = 0; i < 9; i++) {
                String name = in.getStringOr("ic2Pattern"+i,"");
                if (name.isEmpty()) continue;
                var actual = getItem(i);
                if (name.equals(key(actual))) samples.setItem(i,actual.copyWithCount(1));
                else {
                    var id = Identifier.tryParse(name);
                    if (id == null || BuiltInRegistries.ITEM.getOptional(id).isEmpty())
                        throw new IllegalArgumentException("Missing old recipe ingredient " + name);
                    samples.setItem(i,stack(name,1));
                }
            }
        } else {
            captureLegacy = true;
            // Real saved positions are copied before any player or hopper can withdraw their stock.
            if (!isEmpty()) capture();
        }
        if (batch != null) batch.invalidate();
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        disabled = in.getBooleanOr("ic2Disabled",false);
        try {
            mode = in.getBooleanOr("ic2Mode",false);
            loadSamples(in);
            rates = calculateRates();
            eu = in.getIntOr("ic2Energy",0);
            progress = in.getIntOr("ic2Progress",0);
            int savedDuration = in.getIntOr("ic2Duration",rates.duration());
            tick = in.getIntOr("ic2Clock",0);
            rate = in.getIntOr("ic2Rate",0);
            int side = in.getIntOr("ic2Default",0);
            if (!kind.name().equals(in.getStringOr("ic2Unit",kind.name())) || eu < 0
                    || progress < 0 || savedDuration < 1 || savedDuration > CRAFT_TICKS || progress >= savedDuration
                    || tick < 0 || tick >= 20 || rate < 0 || rate > 1000 || side < 0 || side > 5)
                throw new IllegalArgumentException("Invalid automation data");
            eu = Math.min(eu,rates.capacity());
            progress = rates.rescale(progress,savedDuration);
            fallback = Direction.from3DDataValue(side);
            priority.restore(in.getIntArray("ic2Priority").orElseGet(() -> new int[0]));
            if (kind.weighted()) priority.exclude(face().get3DDataValue());
            if (nativeTank != null && !nativeTank.pending()) tank.restore(in.getStringOr("ic2FluidId",""),in.getIntOr("ic2Amount",0));
            previous = in.getStringOr("ic2Recipe","");
        } catch (IllegalArgumentException invalid) {
            disabled = true;
            System.getLogger("ic2").log(System.Logger.Level.WARNING,"Disabled automation at " + getBlockPos(),invalid);
        }
    }
}
