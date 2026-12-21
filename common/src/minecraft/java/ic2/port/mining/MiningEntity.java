package ic2.port.mining;

import dev.architectury.registry.menu.ExtendedMenuDataProvider;
import ic2.api.energy.EnergyNode;
import ic2.api.item.IMiningDrill;
import ic2.port.MachineContainers;
import ic2.port.energy.Cable;
import ic2.port.energy.StorageSlots;
import ic2.port.transport.Upgrades;
import ic2.api.transport.FluidPort;
import ic2.port.transport.NativeTank;
import ic2.port.EnergyNetwork;
import ic2.port.IndustrialInventory;
import ic2.port.config.ExperimentalConfig;
import ic2.port.energy.EnergizedItem;
import ic2.port.transport.FluidSlots;
import ic2.port.mining.Mining.DrillCycle;
import ic2.port.mining.Mining.Job;
import ic2.port.mining.Mining.Machine;
import ic2.port.mining.Mining.Scanner;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import static ic2.port.mining.Mining.Machine.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/**
 * Miner: drill 0, pipe/filler 1, OD/OV scanner 2, battery 3, upgrade 4, buffer 9..23.
 * Advanced: scanner 2, battery 3, upgrades 4..7, filters 9..23. Old overflow slots migrate once.
 * Pump: empty container 0, filled 1, battery 3, upgrades 4..7.
 */
final class MiningEntity extends IndustrialInventory implements EnergyNode, FluidPort, NativeTank.Owner, ExtendedMenuDataProvider<Integer> {
    final Machine kind;
    final PumpTank tank = new PumpTank();
    private final NativeTank nativeTank;
    @Override public NativeTank nativeTank() { return nativeTank; }
    private final Mining.Work work = new Mining.Work();
    private final int tier;
    private int eu, delay = 2, cursor, scannedDepth, settings;
    private boolean disabled, recoverOverflow, tickingUpgrades;
    private int lastX, lastZ, speed, storage;
    private PumpProfile pumpProfile = PumpProfile.BASE;
    private Scanner scanner = Scanner.NONE;
    BlockPos liquid;
    private BlockPos workingAt;

    MiningEntity(BlockPos pos, BlockState state) {
        super(MiningContent.type.get(), pos, state, machine(state).rows);
        kind = machine(state);
        nativeTank = kind == PUMP ? new NativeTank(this,
                new NativeTank.Contents(PumpTank.CAPACITY,tank::fluid,tank::amount,tank::restore),
                side -> false, side -> side != null && !disabled, id -> false) : null;
        tier = kind.tier((int)ExperimentalConfig.number("balance/minerDischargeTier", 1));
    }
    private static Machine machine(BlockState state) { return ((MiningContent.MiningBlock)state.getBlock()).kind; }
    private int countUpgrade(String name) {
        if (kind == MINER) return 0;
        int amount = 0;
        for (int i = 4; i < 8; i++) if (key(getItem(i)).equals(name)) amount += getItem(i).getCount();
        return amount;
    }
    @Override public int sinkTier() { return Math.min(5, tier + countUpgrade("ic2:transformer_upgrade")); }
    int energy() { return eu; }
    private int capacity() { return kind == PUMP ? pumpProfile.capacity() : kind.capacity; }
    @Override public int demandedEu() { return disabled ? 0 : capacity() - eu; }
    @Override public void insertEu(int amount) {
        if (amount < 0 || amount > demandedEu()) throw new IllegalArgumentException("Invalid mining debit");
        eu += amount;
        setChanged();
    }
    @Override public boolean hasFluidPort() { return kind == PUMP; }
    @Override public long fill(String id, long amount, boolean simulate) { return 0; }
    @Override public String fluidId() { return disabled ? "" : tank.fluid(); }
    @Override public long drain(String id, long amount, boolean simulate) {
        if (kind != PUMP || disabled || !nativeTank.directAccess()) return 0;
        int drained = tank.drain(id, amount, simulate);
        if (!simulate && drained > 0) setChanged();
        return drained;
    }

    @Override public int getMaxStackSize() { return 64; }

    // Cables, fluid pipes, barrels and crop sticks were not ItemBlocks in 1.12.2.
    private static boolean filler(ItemStack stack, String id) {
        if (!(stack.getItem() instanceof BlockItem)) return false;
        if (!id.startsWith("ic2:")) return true;
        String path = id.substring(4);
        return !path.equals("barrel") && !path.equals("crop_stick") && !Cable.TYPES.containsKey(path)
                && !path.startsWith("bronze_pipe_") && !path.startsWith("steel_pipe_");
    }

    static boolean accepts(Machine kind, int slot, ItemStack stack, int tier) {
        if (stack.isEmpty() || stack.getCount() > stack.getMaxStackSize()) return false;
        String id = key(stack);
        return switch (slot) {
            case 0 -> kind == MINER ? stack.getItem() instanceof IMiningDrill :
                    kind == PUMP && FluidSlots.accepts(stack,true,"");
            case 1 -> kind == MINER && filler(stack, id);
            case 2 -> kind != PUMP && Scanner.from(id) != Scanner.NONE;
            case 3 -> (kind != MINER || !stack.is(Items.REDSTONE)) && StorageSlots.accepts(1, stack, tier);
            case 4, 5, 6, 7 -> (kind != MINER || slot == 4) && MiningLayout.of(kind).acceptsUpgrade(id);
            default -> kind != PUMP && slot >= 9 && slot < 24;
        };
    }

    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        return !disabled && accepts(kind, slot, stack, sinkTier());
    }

    @Override public int[] getSlotsForFace(Direction side) {
        if (disabled) return new int[0];
        return switch (kind) {
            case PUMP -> new int[]{0, 1};
            case ADVANCED_MINER -> new int[]{2};
            case MINER -> MINER_IO.clone();
        };
    }

    private static final int[] MINER_IO = {0, 1, 2, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23};
    private static boolean prefers(int slot, Direction side) {
        return slot < 2 ? side == Direction.UP : slot == 2 ? side == Direction.DOWN : side.getAxis().isHorizontal();
    }

    private boolean allowed(int slot, Direction side, ItemStack input) {
        // InvSide gives the preferred group priority only if it can participate.
        if (disabled) return false;
        if (kind == PUMP) return input == null ? slot == 1 : slot == 0;
        if (kind == ADVANCED_MINER) return slot == 2;
        if (slot < 0 || slot > 23 || slot > 2 && slot < 9) return false;
        if (input == null && tickingUpgrades) return slot >= 9;
        if (prefers(slot, side)) return true;
        for (int other : MINER_IO) {
            if (prefers(other, side) && (input == null ? !getItem(other).isEmpty() : canPlaceItem(other, input)))
                return false;
        }
        return true;
    }

    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
        return canPlaceItem(slot, stack) && allowed(slot, side, stack);
    }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return allowed(slot, side, null);
    }

    @Override public Integer getExtraData(ServerPlayer player) { return kind.ordinal(); }
    @Override public StreamCodec<? super RegistryFriendlyByteBuf, Integer> getExtraDataCodec() {
        return ByteBufCodecs.VAR_INT;
    }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory inventory) {
        return new MiningMenu(id, inventory, kind, this);
    }

    int reading(int index) {
        return switch (index) {
            case 0 -> eu & 0xffff;
            case 1 -> eu >>> 16;
            case 2 -> capacity() & 0xffff;
            case 3 -> capacity() >>> 16;
            case 4 -> work.progress();
            case 5 -> kind == PUMP ? pumpProfile.ticks() : work.ticks();
            case 6, 15 -> {
                if (tank.amount() == 0) yield 0;
                var type = BuiltInRegistries.FLUID.getValue(Identifier.parse(tank.fluid()));
                int id = BuiltInRegistries.FLUID.getId(type);
                yield index == 6 ? id & 0xffff : id >>> 16;
            }
            case 7 -> tank.amount();
            case 8 -> settings;
            case 9 -> getBlockState().getValue(LIT) ? 1 : 0;
            case 10, 11, 12 -> {
                if (kind != ADVANCED_MINER || scanner == Scanner.NONE || cursor == 0) yield 0;
                var target = scanner.at(cursor - 1);
                yield index == 10 ? target.x() : index == 11 ? -target.depth() : target.z();
            }
            case 13 -> disabled ? 1 : 0;
            case 14 -> sinkTier();
            default -> throw new IndexOutOfBoundsException(index);
        };
    }

    boolean button(int event) {
        if (disabled || !MiningLayout.of(kind).canPress(event, getBlockState().getValue(LIT))) return false;
        if (event == 0) cursor = 0;
        else settings ^= event;
        setChanged();
        return true;
    }

    static boolean loaded(ServerLevel level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos)
                && level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }

    static void tick(Level level, BlockPos pos, BlockState state, MiningEntity entity) {
        if (entity.disabled || !(level instanceof ServerLevel server)
                || entity.nativeTank != null && entity.nativeTank.pending()) return;
        if (entity.recoverOverflow) entity.recoverLegacyOverflow(server);
        if (entity.kind == PUMP) entity.configurePump();
        int before = entity.eu;
        int supplied = entity.kind == MINER && entity.getItem(3).is(Items.REDSTONE) ? 0
                : StorageSlots.discharge(entity.getItem(3), entity.sinkTier(), entity.demandedEu());
        entity.eu += supplied;
        if (entity.kind != PUMP) {
            Scanner scanner = Scanner.from(key(entity.getItem(2)));
            if (scanner != entity.scanner) {
                entity.cursor = entity.scannedDepth = 0;
                entity.scanner = scanner;
                entity.work.clear();
                entity.setChanged();
            }
            if (scanner != Scanner.NONE) entity.eu -= EnergizedItem.transfer(entity.getItem(2),
                    entity.kind == MINER ? 2 : entity.sinkTier(), entity.eu, false);
            if (entity.kind == MINER && entity.getItem(0).getItem() instanceof IMiningDrill)
                entity.eu -= EnergizedItem.transfer(entity.getItem(0), 3, entity.eu, false);
        }
        if (entity.kind == MINER) entity.itemUpgrades(server);
        boolean active = switch (entity.kind) {
            case PUMP -> entity.pump(server, state.getValue(FACING));
            case MINER -> entity.bore(server);
            case ADVANCED_MINER -> entity.scan(server);
        };
        if (entity.kind == PUMP) {
            entity.bottle();
            entity.itemUpgrades(server);
        }
        if (supplied != 0 || before != entity.eu || active) entity.setChanged();
        if (state.getValue(LIT) != active) level.setBlock(pos, state.setValue(LIT, active), Block.UPDATE_CLIENTS);
        if (entity.delay > 0) {
            entity.delay--;
            entity.setChanged();
        } else EnergyNetwork.enqueue(level, pos, entity);
    }

    private void itemUpgrades(ServerLevel level) {
        tickingUpgrades = true;
        try {
            for (int index = 4; index < (kind == MINER ? 5 : 8); index++) {
                var stack = getItem(index);
                if (stack.isEmpty()) continue;
                if (kind == PUMP && key(stack).equals("ic2:fluid_ejector_upgrade"))
                    MachineContainers.fluidUpgrade(level, worldPosition, this, stack);
                else Upgrades.operate(level, worldPosition, this, index);
            }
        } finally {
            tickingUpgrades = false;
        }
    }

    private boolean advance(Job job, BlockPos target) { return advance(job, target, null); }

    private boolean advance(Job job, BlockPos target, DrillCycle custom) {
        if (!target.equals(workingAt) || work.job() != job || !Objects.equals(custom, work.custom())) {
            workingAt = target;
            work.restore(job, 0, custom);
            setChanged();
        }
        if (!work.advance(eu)) return false;
        eu -= work.rate();
        return true;
    }

    private boolean bore(ServerLevel level) {
        liquid = null;
        BlockPos origin = getBlockPos(), at = origin.below();
        Block pipe = MiningContent.pipe.get();
        while (level.isInWorldBounds(at) && level.getBlockState(at).is(pipe)) {
            boolean tip = level.getBlockState(at).getValue(TIP);
            at = at.below();
            if (tip) break;
        }
        BlockPos tip = at.above();
        if (getItem(0).isEmpty()) {
            if (tip.equals(origin)) return false;
            if (advance(Job.WITHDRAW, tip)) return true;
            if (!work.ready() || eu < 3) return false;
            if (!level.removeBlock(tip, false)) return false;
            work.clear();
            scannedDepth = lastX = lastZ = 0;
            store(level, new ItemStack(pipe));
            var filler = getItem(1);
            if (filler.getItem() instanceof BlockItem item && item.getBlock() != pipe && canPlaceItem(1, filler)) {
                var replacement = item.getBlock().defaultBlockState();
                if (!replacement.hasBlockEntity() && replacement.canSurvive(level, tip)
                        && level.setBlockAndUpdate(tip, replacement)) removeItem(1, 1);
            }
            return true;
        }
        if (!(getItem(0).getItem() instanceof IMiningDrill)) return false;
        if (!tip.equals(origin) && level.getBlockState(tip).getValue(TIP) && scanner != Scanner.NONE) {
            int depth = origin.getY() - tip.getY();
            if (scannedDepth != depth) {
                if (!EnergizedItem.consume(getItem(2), scanner.layerCost)) return false;
                scannedDepth = depth;
                lastX = lastZ = 0;
                setChanged();
            }
            BlockPos target = findOre(level, tip, depth);
            if (target != null) return mine(level, target, false);
        }
        if (!getItem(1).is(pipe.asItem())) return false;
        if (level.isInWorldBounds(at) && mine(level, at, true)) return true;
        // The original retracts the tip when further descent fails. The pipe itself is retained.
        if (!tip.equals(origin) && level.getBlockState(tip).is(pipe) && level.getBlockState(tip).getValue(TIP))
            level.setBlockAndUpdate(tip, pipe.defaultBlockState());
        return false;
    }

    private BlockPos findOre(ServerLevel level, BlockPos tip, int depth) {
        var ores = new ValuableOres();
        for (int x = -scanner.radius; x <= scanner.radius; x++) {
            candidate: for (int z = -scanner.radius; z <= scanner.radius; z++) {
                if (x == 0 && z == 0) continue;
                BlockPos ore = tip.offset(x, 0, z);
                if (!loaded(level, ore)) continue;
                var state = level.getBlockState(ore);
                if (state.isAir()) continue;
                if (!canMine(level, ore, state) || ores.sample(level, ore, state).isEmpty()) continue;
                int previousX = 0, previousZ = 0;
                for (var step : Mining.approach(x, depth, z)) {
                    BlockPos pos = tip.offset(step.x(), 0, step.z());
                    if (!loaded(level, pos)) continue candidate;
                    BlockState blocking = level.getBlockState(pos);
                    // The drill spends 20 ticks moving through an empty tunnel as well.
                    boolean next = previousX == lastX && previousZ == lastZ;
                    previousX = step.x();
                    previousZ = step.z();
                    if (!next && (blocking.isAir() || flowing(blocking))) continue;
                    if (blocking.getBlock() instanceof LiquidBlock && !flowing(blocking)) {
                        if (canPump(level, blocking)) return pos;
                        continue candidate;
                    }
                    if (flowing(blocking) || canMine(level, pos, blocking)) return pos;
                    continue candidate;
                }
            }
        }
        return null;
    }

    // Before choosing a lateral route, TileEntityMiner simulates pumping the exact source.
    // A full, incompatible or already linked pump must not stall all other ore candidates.
    private boolean canPump(ServerLevel level, BlockState source) {
        String id = BuiltInRegistries.FLUID.getKey(source.getFluidState().getType()).toString();
        for (var side : Direction.values()) {
            if (side == Direction.DOWN) continue; // A pump never links to the machine above it.
            BlockPos at = worldPosition.relative(side);
            if (loaded(level, at) && level.getBlockEntity(at) instanceof MiningEntity unit
                    && unit.kind == PUMP && !unit.disabled && unit.tank.room(id) >= 1000
                    && PumpSource.linkedMiner(level, at) == this) return true;
        }
        return false;
    }

    private static boolean flowing(BlockState state) {
        return state.getBlock() instanceof LiquidBlock && !state.getFluidState().isSource();
    }

    private boolean canMine(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.hasBlockEntity() || state.is(MiningContent.pipe.get()) || state.getDestroySpeed(level, pos) < 0
                || !state.getFluidState().isEmpty()) return false;
        return kind == ADVANCED_MINER || !state.requiresCorrectToolForDrops() || state.is(Blocks.COBWEB)
                || getItem(0).isCorrectToolForDrops(state);
    }

    private boolean mine(ServerLevel level, BlockPos target, boolean down) {
        var state = level.getBlockState(target);
        // A flowing block is drilled at normal cost. Only an actual source is offered to a pump.
        // Never mistake the water inside a waterlogged block for a removable liquid block.
        if (state.getBlock() instanceof LiquidBlock && !flowing(state)) {
            liquid = target;
            return false;
        }
        if (!flowing(state) && !canMine(level, target, state)) return false;
        var tool = getItem(0);
        if (!(tool.getItem() instanceof IMiningDrill drill)) return false;
        Job job = state.isAir() ? Job.AIR : Job.drill(key(tool));
        DrillCycle custom = null;
        if (job == Job.NONE) {
            var sample = tool.copy();
            int rate = drill.energyUse(sample, level, target, state);
            int ticks = drill.breakTime(sample, level, target, state);
            if (rate < 0 || ticks < 0) return false;
            custom = new DrillCycle(key(tool), rate, ticks);
            job = Job.CUSTOM;
        }
        if (advance(job, target, custom)) return true;
        if (!work.ready()) return false;
        int cost = job.lift(getBlockPos().getY() - target.getY());
        if (eu < cost) return false;
        // A drill can refuse to break the block. A denied action must not consume tool charge.
        ItemStack used = null;
        if (!state.isAir()) {
            used = tool.copy();
            if (!drill.breakBlock(used, level, target, state) || level.getBlockState(target) != state
                    || getItem(0) != tool || used.getCount() > tool.getCount()) return false;
        }
        Block pipe = MiningContent.pipe.get();
        var replacement = down ? pipe.defaultBlockState().setValue(TIP, true) : Blocks.AIR.defaultBlockState();
        List<ItemStack> loot = state.isAir() ? List.of() : drops(level, target, state, job == Job.IRIDIUM, false);
        // Moving laterally through air advances the drill without a block mutation.
        if ((down || !state.isAir()) && !level.setBlockAndUpdate(target, replacement)) return false;
        if (used != null) setItem(0, used);
        eu -= cost;
        if (!down) {
            lastX = target.getX() - worldPosition.getX();
            lastZ = target.getZ() - worldPosition.getZ();
        } else {
            removeItem(1, 1);
            if (level.getBlockState(target.above()).is(pipe))
                level.setBlockAndUpdate(target.above(), pipe.defaultBlockState());
        }
        work.clear();
        loot.forEach(drop -> store(level, drop));
        return true;
    }

    private boolean scan(ServerLevel level) {
        if (scanner == Scanner.NONE || eu < 512 || EnergyNetwork.signal(level, getBlockPos(), this, 4, 8)
                || EnergizedItem.charge(getItem(2)) < 64) return false;
        if (scanner.at(cursor).depth() > getBlockPos().getY() - level.getMinY()) return false;
        if (advance(Job.ADVANCED, getBlockPos()) && !work.ready()) return true;
        work.clear();
        int count = 5 * (1 + countUpgrade("ic2:overclocker_upgrade"));
        // Bound unloaded-position skips separately so an absent neighbour cannot stall a pass or load chunks.
        for (int skipped = 0; skipped < 256 && count > 0; ) {
            var step = scanner.at(cursor);
            BlockPos target = getBlockPos().offset(step.x(), -step.depth(), step.z());
            if (target.getY() < level.getMinY()) break;
            if (!loaded(level, target)) {
                skipped++;
                cursor++;
                continue;
            }
            if (!EnergizedItem.consume(getItem(2), 64)) break;
            count--;
            cursor++;
            BlockState state = level.getBlockState(target);
            if (state.isAir() || !canMine(level, target, state)) continue;
            var loot = drops(level, target, state, false, settings >= 2);
            if (loot.isEmpty() || !matches(loot)) continue;
            if (level.removeBlock(target, false)) {
                eu -= 512;
                loot.forEach(drop -> store(level, drop));
            }
            break;
        }
        return true;
    }

    private boolean matches(List<ItemStack> drops) {
        // TileEntityAdvMiner compares each possible drop with StackUtil.checkItemEquality.
        // A named sample is distinct. Charge and damage alone do not change the match.
        for (int i = 9; i < 24; i++) {
            var filter = getItem(i);
            if (filter.isEmpty()) continue;
            for (var drop : drops) if (Upgrades.sortingMatch(drop, filter)) return (settings & 1) != 0;
        }
        return (settings & 1) == 0;
    }

    private List<ItemStack> drops(ServerLevel level, BlockPos pos, BlockState state, boolean fortune, boolean silk) {
        var pick = new ItemStack(Items.DIAMOND_PICKAXE);
        if (fortune || silk) pick.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(silk ? Enchantments.SILK_TOUCH : Enchantments.FORTUNE), silk ? 1 : 3);
        return Block.getDrops(state, level, pos, null, null, pick);
    }

    private void store(ServerLevel level, ItemStack incoming) {
        if (kind == MINER) {
            for (int i = 9; i < 24; i++) {
                var present = getItem(i);
                if (!present.isEmpty() && !ItemStack.isSameItemSameComponents(present, incoming)) continue;
                int room = Math.min(incoming.getMaxStackSize(), getMaxStackSize()) - present.getCount();
                int move = Math.min(incoming.getCount(), room);
                if (move > 0) add(i, incoming.split(move));
                if (incoming.isEmpty()) return;
            }
            Block.popResource(level, getBlockPos().above(), incoming);
            return;
        }
        for (Direction direction : Direction.values()) {
            var neighbor = getBlockPos().relative(direction);
            if (loaded(level, neighbor) && level.getBlockEntity(neighbor) instanceof Container inventory
                    && !(inventory instanceof MiningEntity)) {
                incoming = HopperBlockEntity.addItem(this, inventory, incoming, direction.getOpposite());
                if (incoming.isEmpty()) return;
            }
        }
        Block.popResource(level, getBlockPos().above(), incoming);
    }

    private void recoverLegacyOverflow(ServerLevel level) {
        recoverOverflow = false;
        // Only versions before the dedicated screen placed drops in the hidden tail of this inventory.
        for (int i = 24; i < 36; i++) {
            var old = removeItemNoUpdate(i);
            if (!old.isEmpty()) {
                setChanged();
                store(level, old);
            }
        }
    }

    private void configurePump() {
        int overclockers = countUpgrade("ic2:overclocker_upgrade");
        int batteries = countUpgrade("ic2:energy_storage_upgrade");
        if (speed == overclockers && storage == batteries) return;
        speed = overclockers;
        storage = batteries;
        var next = PumpProfile.of(speed, storage);
        if (work.job() == Job.PUMP)
            work.restore(Job.PUMP, next.rescale(work.progress(), pumpProfile.ticks()));
        pumpProfile = next;
        eu = Math.min(eu, capacity());
        setChanged();
    }

    private void bottle() {
        var input = getItem(0);
        if (tank.amount() == 0 || !canPlaceItem(0, input)) return;
        String fluid = tank.fluid();
        int moved = FluidSlots.exchange(this,0,1,true,fluid,tank.amount());
        if (moved > 0) tank.drain(fluid,moved,false);
    }

    private boolean pump(ServerLevel level, Direction face) {
        if (!pumpProfile.hasReserve(eu) || tank.amount() == PumpTank.CAPACITY) return false;
        var source = PumpSource.find(level, getBlockPos(), face, tank);
        if (source == null) return false;
        work.select(Job.PUMP);
        workingAt = source.pos();
        if (work.advance(eu, pumpProfile.demand(), pumpProfile.ticks())) {
            eu -= pumpProfile.demand();
            return true;
        }
        if (!source.collect(level, tank)) return false;
        work.clear();
        return true;
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putString("ic2Mining", kind.name());
        out.putInt("ic2Energy", eu);
        out.putInt("ic2Delay", delay);
        out.putInt("ic2Cursor", cursor);
        out.putInt("ic2ScannedDepth", scannedDepth);
        out.putInt("ic2LastX", lastX);
        out.putInt("ic2LastZ", lastZ);
        if (kind == PUMP) out.putInt("ic2PumpDuration", pumpProfile.ticks());
        out.putInt("ic2Mode", settings);
        out.putString("ic2Scanner", scanner.name());
        out.putString("ic2Job", work.job().name());
        if (work.custom() != null) {
            out.putString("ic2Drill", work.custom().item());
            out.putInt("ic2DrillRate", work.rate());
            out.putInt("ic2DrillTicks", work.ticks());
        }
        out.putInt("ic2Progress", work.progress());
        if (workingAt != null) out.putLong("ic2WorkingAt", workingAt.asLong());
        out.putString("ic2Fluid", tank.fluid());
        out.putInt("ic2Amount", tank.amount());
        if (disabled) out.putBoolean("ic2Disabled", true);
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        disabled = in.getBooleanOr("ic2Disabled", false);
        try {
            eu = in.getIntOr("ic2Energy", 0);
            delay = in.getIntOr("ic2Delay", 2);
            cursor = in.getIntOr("ic2Cursor", 0);
            scannedDepth = in.getIntOr("ic2ScannedDepth", 0);
            lastX = in.getIntOr("ic2LastX", 0);
            lastZ = in.getIntOr("ic2LastZ", 0);
            settings = in.getIntOr("ic2Mode", 0);
            scanner = Scanner.valueOf(in.getStringOr("ic2Scanner", "NONE"));
            Job job = Job.valueOf(in.getStringOr("ic2Job", "NONE"));
            DrillCycle custom = job == Job.CUSTOM && kind == MINER
                    ? new DrillCycle(in.getStringOr("ic2Drill", ""), in.getIntOr("ic2DrillRate", -1),
                            in.getIntOr("ic2DrillTicks", -1)) : null;
            work.restore(job, in.getIntOr("ic2Progress", 0), custom);
            workingAt = work.job() == Job.NONE ? null : BlockPos.of(in.getLongOr("ic2WorkingAt", 0));
            if (nativeTank == null || !nativeTank.pending())
                tank.restore(in.getStringOr("ic2Fluid", ""), in.getIntOr("ic2Amount", 0));
            recoverOverflow = kind == ADVANCED_MINER;
            if (kind == PUMP) {
                speed = countUpgrade("ic2:overclocker_upgrade");
                storage = countUpgrade("ic2:energy_storage_upgrade");
                pumpProfile = PumpProfile.of(speed, storage);
                if (work.job() == Job.PUMP)
                    work.restore(Job.PUMP, pumpProfile.rescale(work.progress(), in.getIntOr("ic2PumpDuration", 20)));
            }
            if (!kind.name().equals(in.getStringOr("ic2Mining", kind.name())) || eu < 0 || eu > capacity()
                    || lastX < -6 || lastX > 6 || lastZ < -6 || lastZ > 6
                    || delay < 0 || delay > 2 || cursor < 0 || cursor > 4096 * 65 * 65
                    || scannedDepth < 0 || scannedDepth > 4096 || settings < 0 || settings > 3
                    || kind != PUMP && tank.amount() > 0) throw new IllegalArgumentException("Invalid mining data");
        } catch (IllegalArgumentException bad) {
            disabled = true;
            System.getLogger("ic2").log(System.Logger.Level.WARNING, "Disabled mining unit at " + getBlockPos(), bad);
        }
    }
}
