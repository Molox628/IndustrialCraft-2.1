package ic2.port.reactor;

import ic2.port.transport.NativeTank;
import ic2.port.transport.ExternalTank;

import ic2.api.energy.EnergyLoss;
import ic2.api.energy.EnergyNode;
import ic2.port.EnergyNetwork;
import ic2.port.audio.AudioContent;
import ic2.port.config.ExperimentalConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.LivingEntity;
import dev.architectury.registry.menu.ExtendedMenuDataProvider;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import ic2.port.transport.FluidSlots;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import static ic2.port.reactor.ReactorContent.*;
import ic2.port.logic.FluidContainers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

/** Server authority for the 3–9 column reactor, including the 5x5x5 coolant vessel. */
public final class ReactorEntity extends ReactorInventory implements EnergyNode, ExtendedMenuDataProvider<Integer>, EnergyLoss.Owner,
        NativeTank.Owner {
    private final NativeTank inlet, outlet;
    private boolean portsAdvertised;
    private int accessRevision;
    private long shellCheckedAt = Long.MIN_VALUE;
    private boolean shellReady;
    @Override public NativeTank nativeTank() { return inlet; }
    @Override public NativeTank secondaryTank() { return outlet; }

    private final EnergyLoss outputLoss = new EnergyLoss();
    @Override public EnergyLoss outputLoss() { return outputLoss; }

    private static final List<BlockPos> SHELL = BlockPos.betweenClosedStream(-2, -2, -2, 2, 2, 2)
            .filter(p -> Math.max(Math.abs(p.getX()), Math.max(Math.abs(p.getY()), Math.abs(p.getZ()))) == 2)
            .map(BlockPos::immutable).toList();
    private final CoolantCircuit coolant = new CoolantCircuit(true);
    private int phase, heat, maxHeat = Reactor.BASE_HEAT, available;
    private double rate, fraction;
    private boolean fluidCooled;
    private int heatOutput;
    private boolean enabled;
    private final List<BlockPos> chambers = new ArrayList<>(6);
    private boolean chambersKnown;

    ReactorEntity(BlockPos pos, BlockState state) {
        super(reactorType.get(), pos, state, ReactorLayout.SIZE, null);
        inlet = new NativeTank(this,
                new NativeTank.Contents(10000,coolant::inputId,coolant::input,
                        (id,after) -> coolant.fill(id,after-coolant.input(),false)),
                side -> side != null && coolantReady(),side -> false,
                id -> CoolantCircuit.COLD.equals(id) || CoolantCircuit.WATER.equals(id));
        outlet = new NativeTank(this,
                new NativeTank.Contents(10000,coolant::fluidId,coolant::output,
                        (id,after) -> coolant.drain(coolant.fluidId(),coolant.output()-after,false)),
                side -> false,side -> side != null && coolantReady(),id -> false);
    }

    public int heat() { return heat; }

    /** A chamber shared by two cores is disconnected, including its visual effects. */
    public boolean ownsChamber(BlockPos chamber) {
        return level != null && level.hasChunkAt(chamber) && level.getBlockState(chamber).is(ReactorContent.chamber.get())
                && attached(level, chamber) == this;
    }
    public int maxHeat() { return maxHeat; }
    public double euPerTick() { return rate; }
    public boolean fluidCooled() { return fluidCooled; }
    int comparator() { return Math.min(15, (int)(15.0 * heat / maxHeat)); }

    @Override public int sourceTier() { return fluidCooled ? -1 : 5; }
    @Override public int availableEu() { return available; }
    @Override public void extractEu(int amount) {
        if (amount < 0 || amount > available) throw new IllegalArgumentException("Invalid reactor draw");
        available -= amount;
        setChanged();
    }

    @Override public int getMaxStackSize(ItemStack stack) {
        return stack.getItem() instanceof PartItem ? 1 : super.getMaxStackSize(stack);
    }

    int currentShape() { return ReactorLayout.shape(countChambers(), fluidCooled); }

    @Override public Integer getExtraData(ServerPlayer player) { return currentShape(); }
    @Override public StreamCodec<? super RegistryFriendlyByteBuf,Integer> getExtraDataCodec() {
        return ByteBufCodecs.VAR_INT;
    }

    @Override protected AbstractContainerMenu createMenu(int id, Inventory player) {
        return new ReactorMenu(id,player,currentShape(),this);
    }

    int menuValue(int field) {
        return switch (field) {
            case ReactorMenu.SHAPE -> currentShape();
            case ReactorMenu.HEAT -> heat;
            case ReactorMenu.LIMIT -> maxHeat;
            case ReactorMenu.EU -> (int)Math.round(rate);
            case ReactorMenu.HU -> heatOutput;
            case ReactorMenu.WATER -> CoolantCircuit.WATER.equals(coolant.inputId()) ? 1 : 0;
            case ReactorMenu.HOT_WATER -> CoolantCircuit.HOT_WATER.equals(coolant.fluidId()) ? 1 : 0;
            case ReactorMenu.INPUT -> coolant.input();
            case ReactorMenu.OUTPUT -> coolant.output();
            default -> throw new IndexOutOfBoundsException(field);
        };
    }

    static boolean accepts(int shape, int slot, ItemStack stack, String outlet) {
        if (stack.isEmpty() || !ReactorLayout.active(shape, slot)) return false;
        if (slot == ReactorLayout.COLD_INPUT) return !coldFluid(stack).isEmpty();
        if (slot == ReactorLayout.EMPTY_INPUT) return FluidSlots.accepts(stack,true,outlet);
        return stack.getItem() instanceof PartItem item &&
                ReactorLayout.accepts(shape,slot,item.part,stack.getDamageValue());
    }

    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        if (slot < 0 || slot >= ReactorLayout.SIZE) return false;
        if (slot < ReactorLayout.GRID && !(stack.getItem() instanceof PartItem)) return false;
        return accepts(currentShape(),slot,stack,coolant.fluidId());
    }

    @Override public int[] getSlotsForFace(Direction face) {
        int shape = currentShape();
        return java.util.stream.IntStream.range(0,ReactorLayout.exposedSize(shape))
                .map(slot -> ReactorLayout.physical(shape,slot)).toArray();
    }

    @Override public boolean canTakeItemThroughFace(int slot, ItemStack item, Direction side) {
        if (slot == ReactorLayout.EMPTY_OUTPUT || slot == ReactorLayout.HOT_OUTPUT) return true;
        if (slot < 0 || slot >= ReactorLayout.GRID || !ReactorLayout.active(currentShape(),slot)) return false;
        // InvSlotReactor is Access.IO. The two populated InvSlotOutput groups take bottom priority.
        return side != Direction.DOWN || getItem(ReactorLayout.EMPTY_OUTPUT).isEmpty()
                && getItem(ReactorLayout.HOT_OUTPUT).isEmpty();
    }

    static String containerId(ItemStack stack) {
        return stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }
    static String coldFluid(ItemStack stack) {
        String id=FluidSlots.contents(stack);
        return CoolantCircuit.WATER.equals(id) || CoolantCircuit.COLD.equals(id) ? id : "";
    }
    static ItemStack replacement(ItemStack in,String fluid) {
        if (in.isEmpty()) return ItemStack.EMPTY;
        String from=containerId(in),to;
        if (!coldFluid(in).isEmpty()) to=from.endsWith("bucket") ? "minecraft:bucket" : "ic2:fluid_cell";
        else to=FluidContainers.fill(from,fluid);
        if (to.isEmpty()) return ItemStack.EMPTY;
        return in.transmuteCopy(BuiltInRegistries.ITEM.getOptional(Identifier.parse(to)).orElseThrow(),1);
    }
    private void processFluidSlots() {
        String cold = coldFluid(getItem(ReactorLayout.COLD_INPUT));
        int room = coolant.fill(cold,1000,true);
        if (room > 0) {
            int moved = FluidSlots.exchange(this,ReactorLayout.COLD_INPUT,ReactorLayout.EMPTY_OUTPUT,false,cold,room);
            coolant.fill(cold,moved,false);
        }
        String hot = coolant.fluidId();
        if (coolant.output() > 0) {
            int moved = FluidSlots.exchange(this,ReactorLayout.EMPTY_INPUT,ReactorLayout.HOT_OUTPUT,true,hot,coolant.output());
            coolant.drain(hot,moved,false);
        }
    }

    int accessRevision() { return accessRevision; }

    boolean inventoryReady() {
        return ReactorAccessEntity.current(this)
                && level.hasChunksAt(worldPosition.offset(-2,-2,-2),worldPosition.offset(2,2,2));
    }

    /** The simulation runs every 20 ticks, but a removed shell must close its ports immediately. */
    boolean coolantReady() {
        if (!fluidCooled || !inventoryReady()) return false;
        if (shellCheckedAt != level.getGameTime()) {
            shellCheckedAt = level.getGameTime();
            shellReady = countChambers()==6 && sealed(worldPosition);
        }
        return shellReady;
    }

    private void invalidateAccess() {
        ++accessRevision;
        shellCheckedAt = Long.MIN_VALUE;
        chambersKnown = false;
    }

    static void structureChanged(ServerLevel level, BlockPos pos, ReactorBlock.Role role) {
        if (role==ReactorBlock.Role.CHAMBER || role==ReactorBlock.Role.CORE) {
            // A second core may also make an existing chamber ambiguous.
            int radius = role==ReactorBlock.Role.CORE ? 2 : 1;
            for (var p : BlockPos.betweenClosed(pos.offset(-radius,-radius,-radius),pos.offset(radius,radius,radius))) {
                if (p.distManhattan(pos)>radius || !level.hasChunkAt(p)) continue;
                if (level.getBlockEntity(p) instanceof ReactorEntity reactor) reactor.invalidateAccess();
            }
        } else if (role==ReactorBlock.Role.HATCH || role==ReactorBlock.Role.PORT
                || role==ReactorBlock.Role.VESSEL || role==ReactorBlock.Role.REDSTONE) {
            for (var offset : SHELL) {
                var center = pos.offset(offset);
                if (level.hasChunkAt(center) && level.getBlockEntity(center) instanceof ReactorEntity reactor
                        && reactor.fluidCooled) reactor.invalidateAccess();
            }
        }
    }

    static ReactorEntity attached(Level level, BlockPos pos) {
        ReactorEntity owner = null;
        for (Direction side : Direction.values()) {
            var p = pos.relative(side);
            if (level.hasChunkAt(p) && level.getBlockEntity(p) instanceof ReactorEntity other) {
                if (owner != null) return null;
                owner = other;
            }
        }
        return owner;
    }

    static ReactorEntity enclosed(Level level, BlockPos pos) {
        for (BlockPos offset : SHELL) {
            BlockPos center = pos.offset(offset);
            if (level.hasChunkAt(center) && level.getBlockEntity(center) instanceof ReactorEntity reactor
                    && reactor.coolantReady()) return reactor;
        }
        return null;
    }

    private int countChambers() { return findChambers(null); }

    private int findChambers(List<BlockPos> found) {
        int count = 0;
        for (Direction side : Direction.values()) {
            var p = worldPosition.relative(side);
            if (level.hasChunkAt(p) && level.getBlockState(p).getBlock() == chamber.get()
                    && attached(level, p) == this) {
                if (found != null) found.add(p);
                count++;
            }
        }
        return count;
    }

    private void refreshChambers() {
        chambers.clear();
        findChambers(chambers);
        // An incomplete chunk neighbourhood can change without a block placement callback.
        chambersKnown = level.hasChunksAt(worldPosition.offset(-2,-2,-2),worldPosition.offset(2,2,2));
    }

    private boolean sealed(BlockPos pos) {
        for (BlockPos offset : SHELL) {
            var p = pos.offset(offset);
            if (!level.hasChunkAt(p)) return false;
            Block b = level.getBlockState(p).getBlock();
            if (b != vessel.get() && b != hatch.get() && b != port.get() && b != redstone.get()) return false;
        }
        return true;
    }

    private boolean fluidStructure() {
        if (chambers.size() != 6 || !sealed(worldPosition)) return false;
        // Reject overlapping coolant vessels.
        for (BlockPos p : BlockPos.betweenClosed(worldPosition.offset(-4, -4, -4), worldPosition.offset(4, 4, 4))) {
            if (level.getBlockEntity(p) instanceof ReactorEntity other && other != this
                    && other.countChambers() == 6 && sealed(p)) return false;
        }
        return true;
    }

    CoolantCircuit portTanks() { return fluidCooled ? coolant : null; }

    int refresh(ReactorPart target, int limit) {
        int shape = currentShape();
        int repaired = 0;
        for (int index = 0; index < ReactorLayout.GRID && repaired < limit; index++) {
            if (!ReactorLayout.active(shape, index)) continue;
            ItemStack stack = getItem(index);
            if (stack.getCount() == 1 && stack.getItem() instanceof PartItem item
                    && CoolantInjector.eligible(target, item.part, stack.getDamageValue())) {
                stack.setDamageValue(0);
                repaired++;
            }
        }
        if (repaired > 0) setChanged();
        return repaired;
    }

    @Override public boolean triggerEvent(int id, int data) {
        return AudioContent.receive(level, worldPosition, getBlockState(), id, data) || super.triggerEvent(id, data);
    }

    private void updatePorts(boolean active) {
        if (active == portsAdvertised || !(level instanceof net.minecraft.server.level.ServerLevel server)
                || !server.getServer().isSameThread()) return;
        portsAdvertised = active;
        invalidateAccess();
        ExternalTank.changed(level,worldPosition);
        for (var side : Direction.values()) {
            var pos = worldPosition.relative(side);
            if (level.hasChunkAt(pos) && level.getBlockState(pos).is(chamber.get())) ExternalTank.changed(level,pos);
        }
        for (var offset : SHELL) {
            var pos = worldPosition.offset(offset);
            if (level.hasChunkAt(pos) && (level.getBlockState(pos).is(port.get())
                    || level.getBlockState(pos).is(hatch.get()))) ExternalTank.changed(level,pos);
        }
    }

    @Override public void setRemoved() {
        super.setRemoved();
        updatePorts(false);
    }

    @Override void serverTick() {
        if (nativeTransferPending()) return;
        if (phase == 0) {
            if (!level.hasChunksAt(worldPosition.offset(-8, -8, -8), worldPosition.offset(8, 8, 8))) {
                rate = available = heatOutput = 0;
                enabled = false;
                setActive(false);
                return;
            }
            runPass();
            if (isRemoved()) return;
        }
        phase = (phase + 1) % Reactor.PERIOD;
        // IC2 offers each tick's production. Unsold whole EU is not stored in the reactor.
        double generated = rate + fraction;
        available = (int)generated;
        fraction = generated - available;
        if (!fluidCooled) {
            EnergyNetwork.enqueue(level, worldPosition, this);
            // A saved reactor can resume anywhere in its 20-tick period. Restore its ports without
            // advancing fuel or heat. Physical owners differ, but the endpoint and EU budget are shared.
            if (!chambersKnown) refreshChambers();
            for (var p : chambers) {
                if (level.hasChunkAt(p) && level.getBlockState(p).is(chamber.get())
                        && level.getBlockEntity(p) instanceof ReactorAccessEntity port)
                    EnergyNetwork.enqueue(level, p, port, this);
            }
        }
        setChanged();
    }

    private void runPass() {
        boolean powered = level.hasNeighborSignal(worldPosition);
        refreshChambers();
        for (var p : chambers) powered |= level.hasNeighborSignal(p);
        fluidCooled = fluidStructure();
        updatePorts(fluidCooled);
        if (fluidCooled) {
            for (BlockPos offset : SHELL) {
                var p = worldPosition.offset(offset);
                if (level.getBlockState(p).getBlock() == redstone.get()) powered |= level.hasNeighborSignal(p);
            }
        }
        int width = chambers.size() + 3;
        Reactor reactor = new Reactor(width, heat);
        for (int slot = 0; slot < ReactorLayout.GRID; slot++) {
            ItemStack stack = getItem(slot);
            if (stack.isEmpty()) continue;
            if (slot % 9 >= width || !(stack.getItem() instanceof PartItem part) || stack.getCount() != 1
                    || stack.getDamageValue() > part.part.capacity) {
                Containers.dropItemStack(level, worldPosition.getX() + .5, worldPosition.getY() + 1,
                        worldPosition.getZ() + .5, removeItemNoUpdate(slot));
            } else {
                reactor.set(slot % 9, slot / 9, new Reactor.Cell(part.part, stack.getDamageValue()));
            }
        }
        double factor = ExperimentalConfig.number("balance/energy/generator/nuclear", 1);
        float hu = (float)(40 * ExperimentalConfig.number("balance/energy/FluidReactor/outputModifier", 1));
        enabled = powered && factor > 0;
        if (fluidCooled) processFluidSlots();
        int huPerMb = CoolantCircuit.WATER.equals(coolant.inputId()) ? CoolantCircuit.waterHeat() : HeatExchangerEntity.huPerMb();
        var result = reactor.cycle(enabled, fluidCooled, coolant.transferable(),
                hu > 0 && Float.isFinite(hu) ? hu : 40, huPerMb);
        coolant.convert(result.coolantUsed());
        heatOutput = result.coolantUsed() * huPerMb;
        rate = Math.clamp(result.euPerTick() * factor, 0.0, Integer.MAX_VALUE);
        heat = Math.max(0, result.heat());
        maxHeat = result.maxHeat();
        for (int y = 0; y < 6; y++) for (int x = 0; x < width; x++) {
            int slot = y * 9 + x;
            var previous = getItem(slot);
            var cell = reactor.get(x, y);
            if (cell == null) {
                if (!previous.isEmpty()) setItem(slot, ItemStack.EMPTY);
            } else if (previous.getItem() instanceof PartItem item && item.part == cell.part()) {
                if (previous.getDamageValue() != cell.damage()) previous.setDamageValue(cell.damage());
            } else {
                setItem(slot, ReactorContent.stack(cell.part()));
            }
        }
        if (!heatEffects(result)) {
            AudioContent.reactor(level, worldPosition, getBlockState(), result.rawEuPerTick(), heat);
            setActive(result.active());
        }
    }

    private boolean heatEffects(Reactor.Result result) {
        float cap = (float)ExperimentalConfig.number("protection/reactorExplosionPowerLimit", 45);
        if (heat < 4000 || cap <= 0 || !(level instanceof ServerLevel server)) return false;
        if (result.overheated()) {
            clearContent();
            for (var p : chambers) server.removeBlock(p, false);
            server.removeBlock(worldPosition, false);
            ic2.port.explosion.Explosions.reactor(server,worldPosition,Math.min(result.explosionPower(),cap));
            return true;
        }
        float power = heat / (float)maxHeat;
        // Match the order of the four random draws in calculateHeatEffects.
        if (power >= .85f && server.getRandom().nextFloat() <= .2f * result.heatEffect()) {
            BlockPos pos = randomNeighbour();
            BlockState old = server.getBlockState(pos);
            if (old.isAir() || old.getDestroySpeed(server, pos) >= 0 && server.getBlockEntity(pos) == null) {
                Block next = !old.isAir() && melts(old) ? Blocks.LAVA : Blocks.FIRE;
                server.setBlock(pos, next.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
        if (power >= .7f) {
            for (var mob : server.getEntitiesOfClass(LivingEntity.class, new AABB(worldPosition).inflate(3))) {
                int amount = (int)(server.getRandom().nextInt(4) * result.heatEffect());
                if (amount > 0)
                    mob.hurtServer(server, ic2.port.equipment.Hazmat.radiation(server), amount);
            }
        }
        if (power >= .5f && server.getRandom().nextFloat() <= result.heatEffect()) {
            BlockPos pos = randomNeighbour();
            BlockState state = server.getBlockState(pos);
            if (state.is(Blocks.WATER) || state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock
                    && ic2.port.fluids.FluidContent.waterMaterial(state.getFluidState().getType()))
                server.removeBlock(pos, false);
        }
        if (power >= .4f && server.getRandom().nextFloat() <= result.heatEffect()) {
            BlockPos pos = randomNeighbour();
            if (catchesFire(server.getBlockState(pos)) && server.getBlockEntity(pos) == null)
                server.setBlock(pos, Blocks.FIRE.defaultBlockState(), Block.UPDATE_ALL);
        }
        return false;
    }

    // 26.4 no longer exposes the 1.12 block Material. Keep wood/leaves/cloth separate
    // from other combustibles and stone/metal/ground separate from glass and sand.
    static boolean catchesFire(BlockState state) {
        var sound = state.getSounds().orElse(null);
        return state.is(BlockTags.LOGS) || state.is(BlockTags.PLANKS) || state.is(BlockTags.LEAVES)
                || state.is(BlockTags.WOOL) || state.is(BlockTags.WOOL_SLABS) || state.is(BlockTags.WOOL_STAIRS)
                || BlockSoundSets.WOOD.equals(sound) || BlockSoundSets.CHERRY_WOOD.equals(sound)
                || BlockSoundSets.NETHER_WOOD.equals(sound) || BlockSoundSets.BAMBOO_WOOD.equals(sound);
    }

    static boolean melts(BlockState state) {
        var sound = state.getSounds().orElse(null);
        if (BlockSoundSets.GLASS.equals(sound) || state.is(Blocks.GRASS_BLOCK)) return false;
        return state.is(Blocks.LAVA) || state.is(Blocks.CLAY) || state.is(BlockTags.DIRT)
                || state.is(Blocks.DIRT_PATH) || state.is(Blocks.FARMLAND)
                || state.is(BlockTags.MINEABLE_WITH_PICKAXE)
                || BlockSoundSets.STONE.equals(sound) || BlockSoundSets.METAL.equals(sound)
                || BlockSoundSets.IRON.equals(sound);
    }

    private BlockPos randomNeighbour() {
        var random = level.getRandom();
        BlockPos pos;
        do {
            pos = worldPosition.offset(random.nextInt(5) - 2, random.nextInt(5) - 2, random.nextInt(5) - 2);
        } while (worldPosition.equals(pos));
        return pos;
    }

    @Override Component status() {
        String output = fluidCooled ? coolant.input() + " → " + coolant.output() + " mB" : rate + " EU/t";
        return getDefaultName().copy().append(" · " + output + " · " + heat + "/" + maxHeat + " HU");
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        EnergyNetwork.saveLoss(out, outputLoss);
        out.putInt("ic2Heat", heat);
        out.putInt("ic2MaxHeat", maxHeat);
        out.putDouble("ic2Output", rate);
        out.putDouble("ic2Fraction", fraction);
        out.putInt("ic2Phase", phase);
        out.putInt("ic2HuOutput", heatOutput);
        out.putBoolean("ic2Enabled", enabled);
        out.putBoolean("ic2Fluid", fluidCooled);
        out.putBoolean("ic2WaterInlet",CoolantCircuit.WATER.equals(coolant.inputId()));
        out.putBoolean("ic2HotWaterOutlet",CoolantCircuit.HOT_WATER.equals(coolant.fluidId()));
        out.putInt("ic2Coolant", coolant.input());
        out.putInt("ic2HotCoolant", coolant.output());
    }

    @Override protected void loadAdditional(ValueInput in) {
        if (nativeTransferPending()) return;
        super.loadAdditional(in);
        EnergyNetwork.loadLoss(in, outputLoss);
        heat = Math.max(0, in.getIntOr("ic2Heat", 0));
        maxHeat = Math.max(Reactor.BASE_HEAT, in.getIntOr("ic2MaxHeat", Reactor.BASE_HEAT));
        phase = Math.clamp(in.getIntOr("ic2Phase", 0), 0, 19);
        fluidCooled = in.getBooleanOr("ic2Fluid", false);
        invalidateAccess();
        heatOutput = fluidCooled ? Math.max(0, in.getIntOr("ic2HuOutput",0)) : 0;
        enabled = in.getBooleanOr("ic2Enabled",false);
        rate = in.getDoubleOr("ic2Output", 0);
        if (fluidCooled || !Double.isFinite(rate) || rate < 0 || rate > Integer.MAX_VALUE) rate = 0;
        fraction = in.getDoubleOr("ic2Fraction", 0);
        if (!(fraction >= 0 && fraction < 1)) fraction = 0;
        coolant.restore(Math.clamp(in.getIntOr("ic2Coolant", 0), 0, 10000),
                Math.clamp(in.getIntOr("ic2HotCoolant", 0), 0, 10000),
                in.getBooleanOr("ic2WaterInlet",false),in.getBooleanOr("ic2HotWaterOutlet",false));
    }
}
