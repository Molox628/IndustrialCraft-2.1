package ic2.port.matter;

import com.mojang.serialization.Codec;
import ic2.api.energy.EnergyNode;
import ic2.api.transport.FluidPort;
import ic2.port.audio.AudioContent;
import ic2.port.transport.NativeTank;
import ic2.port.EnergyNetwork;
import ic2.port.IndustrialInventory;
import ic2.port.config.ExperimentalConfig;
import ic2.port.logic.ReplicatorWork;
import ic2.port.energy.StorageSlots;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import ic2.port.MachineContainers;
import ic2.port.transport.Upgrades;
import ic2.port.transport.FluidSlots;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import static ic2.port.matter.MatterLayout.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** 0 feed, 1 product, 2 crystal or empty cell, 3 battery, 4 cell return, 5-8 upgrades. */
final class MatterEntity extends IndustrialInventory implements EnergyNode, FluidPort, NativeTank.Owner, MatterMenu.Source {
    private final NativeTank tankPort;
    @Override public NativeTank nativeTank() { return tankPort; }

    private static final String UU = "ic2:uu_matter";
    private Scan scanState = Scan.IDLE;
    private final String kind;
    private final int generationCost;
    private final List<String> patterns = new ArrayList<>();
    private int eu, lastEu, scrap, tank, scanTicks, selection, mode;
    private final ReplicatorWork work = new ReplicatorWork();
    private String current = "";
    private boolean paused;
    private int soundState;

    MatterEntity(BlockPos pos, BlockState state) {
        super(MatterContent.type.get(), pos, state, 1);
        kind = ((MatterContent.MatterBlock) state.getBlock()).name;
        // Both original UU tanks use Access.IO. Their container slots remain directional.
        tankPort = !hasFluidPort() ? null : new NativeTank(this,
                new NativeTank.Contents(tankCapacity(),() -> UU,() -> tank,(id,amount) -> tank=amount),
                side -> side != null,side -> side != null,UU::equals);
        generationCost = Math.clamp(Math.round(1000000 * ExperimentalConfig.number("balance/uuEnergyFactor", 1)), 1, Integer.MAX_VALUE / 6);
    }

    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        if (!MatterMenu.accepts(kind,slot,stack,sinkTier(),0,tank)) return false;
        return !kind.equals(SCANNER) || slot != 0 || !(level instanceof ServerLevel server)
                || !WorldIndex.get(server).find(key(stack)).isEmpty();
    }

    @Override public int getMaxStackSize(ItemStack stack) {
        if (kind.equals(SCANNER) && !key(stack).equals("ic2:crystal_memory")
                && !StorageSlots.accepts(1,stack,sinkTier())) return 1;
        return Math.min(64,super.getMaxStackSize(stack));
    }

    // No automatic access to the discharge socket, recovery slots or modules.
    // The disk is a physical IO slot, distinct from a stored pattern.
    @Override public int[] getSlotsForFace(Direction face) {
        return switch (kind) {
            case GENERATOR -> new int[]{0, 1, 2};
            case SCANNER -> new int[]{0, 2};
            case STORAGE -> new int[]{2};
            case REPLICATOR -> new int[]{0, 4, 1};
            default -> new int[0];
        };
    }

    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack item, Direction face) {
        if (slot != 0 && slot != 2 || !canPlaceItem(slot, item)) return false;
        return slot != 2 || !kind.equals(SCANNER) || face != Direction.UP || !canPlaceItem(0, item);
    }

    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction face) {
        return switch (kind) {
            case SCANNER, STORAGE -> slot == 2;
            case GENERATOR -> slot == 1;
            case REPLICATOR -> slot == 1 || slot == 4;
            default -> false;
        };
    }

    int signal() {
        if (!kind.equals(GENERATOR)) return 0;
        var input = getItem(0);
        return input.isEmpty() ? (scrap > 0 ? 1 : 0) : 1 + input.getCount() * 14 / input.getMaxStackSize();
    }

    private int upgrades(String id) {
        int count = 0;
        for (int i = 5; i <= 8; i++) if (key(getItem(i)).equals(id)) count += getItem(i).getCount();
        return count;
    }

    private int capacity() {
        return switch (kind) {
            case GENERATOR -> generationCost;
            case SCANNER -> 512000;
            case REPLICATOR -> 2000000 + 10000 * upgrades("ic2:energy_storage_upgrade");
            default -> 0;
        };
    }

    @Override public int sinkTier() {
        if (kind.equals(STORAGE)) return -1;
        int tier = kind.equals(GENERATOR) ? (int)ExperimentalConfig.number("balance/matterFabricatorTier", 3) : 4;
        return Math.clamp(tier + upgrades("ic2:transformer_upgrade"), 1, 13);
    }
    @Override public int demandedEu() { return paused ? 0 : Math.max(0, capacity() - eu); }
    @Override public void insertEu(int amount) {
        if (amount < 0 || amount > demandedEu()) throw new IllegalArgumentException("Invalid EU transfer");
        eu += amount;
        setChanged();
    }
    private int tankCapacity() { return kind.equals(GENERATOR) ? 8000 : 16000; }
    @Override public String fluidId() { return hasFluidPort() && tank > 0 ? UU : ""; }
    @Override public boolean hasFluidPort() { return kind.equals(GENERATOR) || kind.equals(REPLICATOR); }
    @Override public long fill(String id, long amount, boolean simulate) {
        if (isRemoved() || nativeTransferPending()) return 0;
        if (!hasFluidPort() || !UU.equals(id) || amount <= 0) return 0;
        int moved = (int)Math.min(amount, tankCapacity() - tank);
        if (!simulate && moved > 0) { tank += moved; setChanged(); }
        return moved;
    }
    @Override public long drain(String id, long amount, boolean simulate) {
        if (isRemoved() || nativeTransferPending()) return 0;
        if (!hasFluidPort() || !UU.equals(id) || amount <= 0) return 0;
        int moved = (int)Math.min(amount, tank);
        if (!simulate && moved > 0) { tank -= moved; setChanged(); }
        return moved;
    }

    static void tick(Level level, BlockPos pos, BlockState state, MatterEntity entity) {
        if (entity.nativeTransferPending()) return;
        if (!(level instanceof ServerLevel server)) return;
        entity.paused = entity.kind.equals(GENERATOR) && EnergyNetwork.signal(level, pos, entity, 5, 9);
        if (!entity.kind.equals(STORAGE)) {
            EnergyNetwork.enqueue(level, pos, entity);
            if (!entity.kind.equals(GENERATOR)) {
                int moved = StorageSlots.discharge(entity.getItem(3), entity.sinkTier(), entity.demandedEu());
                if (moved > 0) entity.insertEu(moved);
            }
        }
        if (entity.kind.equals(GENERATOR)) entity.move();
        boolean active = switch (entity.kind) {
            case GENERATOR -> entity.generate();
            case SCANNER -> entity.scan(server);
            case STORAGE -> false;
            case REPLICATOR -> entity.replicate(server);
            default -> false;
        };
        if (entity.kind.equals(REPLICATOR)) entity.move();
        if (active && !entity.kind.equals(GENERATOR)) entity.setChanged();
        if (state.getValue(BlockStateProperties.LIT) != active)
            level.setBlock(pos, state.setValue(BlockStateProperties.LIT, active), Block.UPDATE_CLIENTS);
    }

    private void move() {
        for (int slot=5; slot<=8; slot++) {
            Upgrades.operate(level,worldPosition,this,slot);
            MachineContainers.fluidUpgrade(level,worldPosition,this,getItem(slot));
        }
    }

    @Override public boolean triggerEvent(int id, int data) {
        return AudioContent.receive(level, worldPosition, getBlockState(), id, data) || super.triggerEvent(id, data);
    }

    private boolean generate() {
        soundState = AudioContent.matter(level,worldPosition,getBlockState(),soundState,paused,eu,scrap);
        if (paused || eu <= 0) return false;
        int bonus = Math.min(scrap, Math.max(0, eu - lastEu));
        eu += 5 * bonus;
        scrap -= bonus;
        if (scrap < 10000 && canPlaceItem(0, getItem(0))) {
            scrap += key(getItem(0)).equals("ic2:scrap_box") ? 45000 : 5000;
            removeItem(0, 1);
        }
        if (eu >= generationCost && tank < 8000) {
            eu -= generationCost;
            tank++;
            setChanged();
        }
        if (tank > 0 && canPlaceItem(2,getItem(2)))
            tank -= FluidSlots.exchange(this,2,1,true,UU,tank);
        if (lastEu != eu || bonus > 0) setChanged();
        lastEu = eu;
        return true;
    }

    private MatterEntity adjacent(String machine) {
        for (Direction side : Direction.values()) {
            var other = worldPosition.relative(side);
            if (level.isLoaded(other) && level.getBlockEntity(other) instanceof MatterEntity entity
                    && entity.kind.equals(machine)) return entity;
        }
        return null;
    }

    private void state(Scan next, boolean reset) {
        if (scanState != next || reset && (!current.isEmpty() || scanTicks != 0)) setChanged();
        if (reset) {
            current = "";
            scanTicks = 0;
        }
        scanState = next;
    }

    /** Completed patterns remain pending, even after the input has gone and the world has reloaded. */
    private boolean scan(ServerLevel server) {
        if (scanTicks == DURATION) return false;
        var input = getItem(0);
        var disk = getItem(2);
        String id = key(input);
        String pattern = input.isEmpty() ? "" : WorldIndex.get(server).find(id);
        MatterEntity storage = adjacent(STORAGE);
        if (input.isEmpty() || !current.isEmpty() && !current.equals(id)) state(Scan.IDLE,true);
        else if (storage == null && !(disk.getItem() instanceof MatterContent.Memory)) state(Scan.NO_STORAGE,true);
        else if (eu < 256) state(Scan.NO_ENERGY,false);
        else if (!canPlaceItem(0,input)) state(Scan.FAILED,false);
        else if (MatterContent.Memory.read(disk).equals(pattern) || storage != null && storage.patterns.contains(pattern))
            state(Scan.ALREADY_RECORDED,true);
        else {
            current = id;
            eu -= 256;
            if (++scanTicks >= DURATION) {
                // Current tracks the actual input until payment, then the normalized pattern.
                current = pattern;
                state(Scan.COMPLETED,false);
                removeItem(0,1);
            } else state(Scan.SCANNING,false);
            return true;
        }
        return false;
    }

    private void record(ServerLevel server) {
        if (scanTicks != DURATION || current.isEmpty() || !Double.isFinite(WorldIndex.get(server).get(current))) {
            state(Scan.FAILED,false);
            return;
        }
        var disk = getItem(2);
        if (disk.getItem() instanceof MatterContent.Memory) MatterContent.Memory.write(disk,current,WorldIndex.get(server).milliBuckets(current));
        else {
            var storage = adjacent(STORAGE);
            if (storage == null || !storage.learn(current)) {
                state(Scan.TRANSFER_ERROR,false);
                return;
            }
        }
        state(Scan.IDLE,true);
    }

    private boolean learn(String pattern) {
        if (pattern.isEmpty() || patterns.contains(pattern)) return false;
        patterns.add(pattern);
        setChanged();
        return true;
    }

    private List<String> entries() {
        if (kind.equals(STORAGE)) return patterns;
        if (!kind.equals(REPLICATOR)) return List.of();
        MatterEntity storage = adjacent(STORAGE);
        return storage == null ? List.of() : storage.patterns;
    }

    private String selected() {
        if (kind.equals(SCANNER)) return scanTicks == DURATION ? current : "";
        var entries = entries();
        return entries.isEmpty() ? "" : entries.get(selection >= entries.size() ? 0 : selection);
    }

    private void refresh() {
        var list = entries();
        if (selection >= list.size()) selection = 0;
        String id = list.isEmpty() ? "" : list.get(selection);
        if (id.equals(current) && (!id.isEmpty() || mode == 0)) return;
        current = id;
        work.reset();
        mode = 0;
        setChanged();
    }

    @Override public boolean event(int event) {
        if (!(level instanceof ServerLevel server) ||
                !MatterLayout.enabled(kind,event,scanState.ordinal(),mode,entries().size())) return false;
        if (kind.equals(SCANNER)) {
            if (event == 0) state(Scan.IDLE,true);
            else record(server);
        } else if (event == 0 || event == 1) {
            selection = MatterLayout.select(selection,entries().size(),event);
            if (kind.equals(REPLICATOR)) refresh();
        } else if (kind.equals(STORAGE)) {
            var disk = getItem(2);
            if (!(disk.getItem() instanceof MatterContent.Memory)) return false;
            if (event == 2) MatterContent.Memory.write(disk,selected(),WorldIndex.get(server).milliBuckets(selected()));
            else {
                String pattern = MatterContent.Memory.read(disk);
                if (!Double.isFinite(WorldIndex.get(server).get(pattern)) || !learn(pattern)) return false;
            }
        } else if (event == 3) {
            mode = 0;
            work.reset();
        } else {
            refresh();
            if (current.isEmpty() || !Double.isFinite(WorldIndex.get(server).get(current))) return false;
            mode = event-3;
        }
        setChanged();
        return true;
    }

    private boolean replicate(ServerLevel server) {
        if (tank < 16000 && canPlaceItem(0,getItem(0)))
            tank += FluidSlots.exchange(this,0,4,false,UU,16000-tank);
        refresh();
        if (mode == 0 || current.isEmpty()) return false;
        String id = current;
        int speed = upgrades("ic2:overclocker_upgrade");
        var output = stack(id, 1);
        if (!fits(1, output)) return false;
        double price = WorldIndex.get(server).get(id);
        if (!work.releasePaidCopy(id, price, speed)) {
            int demand = (int)Math.round(Math.min(Integer.MAX_VALUE, 512 * Math.pow(1.6, speed)));
            if (eu < demand) return false;
            var step = work.advance(price, speed, tank);
            if (step == null) return false;
            tank -= step.drain();
            eu -= demand;
            if (!step.finished()) return true;
        }
        add(1, output);
        if (mode == 1) mode = 0;
        return true;
    }

    @Override public String panel() {
        return kind.equals(GENERATOR) && !getItem(3).isEmpty() ? RECOVERY : kind;
    }

    private double target() {
        String id = selected();
        return id.isEmpty() || !(level instanceof ServerLevel server) ? 0 : WorldIndex.get(server).milliBuckets(id);
    }

    @Override public int field(Field field) {
        return switch (field) {
            case EU -> eu;
            case CAPACITY -> capacity();
            case TIER -> sinkTier();
            case TANK -> tank;
            case SCRAP -> scrap;
            case PROGRESS -> kind.equals(SCANNER) ? scanTicks : work.processed() == 0 ? 0 :
                    Math.clamp((int)Math.round(100 * work.processed() / target()),0,100);
            case TARGET -> kind.equals(SCANNER) ? DURATION : 100;
            case MODE -> mode;
            case INDEX -> selection;
            case SIZE -> entries().size();
            case ITEM -> {
                String id = selected();
                yield id.isEmpty() ? 0 : BuiltInRegistries.ITEM.getId(stack(id,1).getItem());
            }
            case COUNT -> 1;
            case COST -> Float.floatToIntBits((float)target());
            case STATE -> scanState.ordinal();
            case MASK -> 0;
        };
    }

    @Override protected AbstractContainerMenu createMenu(int id, Inventory player) {
        return new MatterMenu(id,player,this);
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("eu", eu); out.putInt("previous", lastEu); out.putInt("scrap", scrap);
        out.putInt("tank", tank); out.putInt("scan", scanTicks); out.putInt("selection", selection);
        out.putInt("mode", mode); out.putDouble("processed", work.processed()); out.putDouble("surplus", work.surplus());
        if (kind.equals(REPLICATOR) && !work.migrating()) {
            out.putDouble("uuProcessed", work.progressBuckets());
            out.putDouble("extraUuStored", work.creditBuckets());
        }
        out.putString("current", current);
        if (kind.equals(SCANNER)) out.putInt("scanState",scanState.ordinal());
        if (!patterns.isEmpty()) out.store("patterns", Codec.STRING.listOf(), patterns);
    }

    @Override protected void loadAdditional(ValueInput in) {
        if (nativeTransferPending()) return;
        super.loadAdditional(in);
        eu = Math.clamp(in.getIntOr("eu", 0), 0, kind.equals(GENERATOR) ? 6 * generationCost : capacity());
        lastEu = Math.clamp(in.getIntOr("previous", 0), 0, eu);
        scrap = Math.clamp(in.getIntOr("scrap", 0), 0, 54999);
        tank = Math.clamp(in.getIntOr("tank", 0), 0, tankCapacity());
        scanTicks = Math.clamp(in.getIntOr("scan",0),0,DURATION);
        scanState = Scan.values()[Math.clamp(in.getIntOr("scanState",0),0,Scan.values().length-1)];
        mode = Math.clamp(in.getIntOr("mode", 0), 0, 2);
        work.load(in.getDoubleOr("processed", 0), in.getDoubleOr("surplus", 0),
                in.getDoubleOr("uuProcessed", -1), in.getDoubleOr("extraUuStored", -1));
        current = in.getStringOr("current", "");
        var saved = Identifier.tryParse(current);
        if (saved == null || BuiltInRegistries.ITEM.getOptional(saved).isEmpty()) current = "";
        if (kind.equals(SCANNER) && scanTicks == DURATION) {
            if (current.isEmpty()) { scanTicks = 0; scanState = Scan.IDLE; }
            else if (scanState != Scan.TRANSFER_ERROR) scanState = Scan.COMPLETED;
        }
        patterns.clear();
        for (String id : in.read("patterns", Codec.STRING.listOf()).orElse(List.of())) {
            var key = Identifier.tryParse(id);
            if (key != null && BuiltInRegistries.ITEM.getOptional(key).isPresent() && !patterns.contains(id)) patterns.add(id);
        }
        selection = Math.max(0,in.getIntOr("selection",0));
        if (kind.equals(STORAGE) && selection >= patterns.size()) selection = 0;
    }
}
