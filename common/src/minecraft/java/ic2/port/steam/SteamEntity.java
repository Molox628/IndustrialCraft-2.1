package ic2.port.steam;

import ic2.api.energy.EnergyLoss;
import ic2.api.energy.EnergyNode;
import ic2.api.energy.HeatSource;
import ic2.api.energy.KineticSource;
import ic2.api.energy.Side;
import ic2.api.transport.FluidPort;
import ic2.port.EnergyNetwork;
import ic2.port.generation.GeneratorInventory;
import ic2.port.generation.GeneratorEntity;
import ic2.port.generation.GeneratorLayout;
import ic2.port.generation.GeneratorMenu;
import ic2.port.transport.FluidSlots;
import ic2.port.transport.ExternalTank;
import ic2.port.transport.NativeTank;
import ic2.port.energy.EnergizedItem;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import static ic2.port.steam.SteamMachine.*;
import static ic2.port.steam.SteamMachine.Type.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

final class SteamEntity extends GeneratorInventory implements EnergyNode, FluidPort, NativeTank.Owner, KineticSource, HeatSource, EnergyLoss.Owner {
    private final EnergyLoss outputLoss = new EnergyLoss();
    @Override public EnergyLoss outputLoss() { return outputLoss; }

    private int received, transmitted, generatedKU;
    private long transmissionTick=Long.MIN_VALUE, turbineTick=Long.MIN_VALUE;
    boolean isTurbine() { return kind == STEAM_KINETIC_GENERATOR; }
    private boolean sunlight;
    // 1.12 used FluidRegistry.getFluid("steam"). Do not turn IC2 steam into itself.
    // Resolve once, on the first server-side access after all fluid registries are bound.
    private static final class SteamProvider {
        static final String ID = BuiltInRegistries.FLUID.keySet().stream().map(Object::toString)
                .filter(SteamMachine::externalSteam).sorted().findFirst().orElse("");
    }

    @Override public String generatorName() { return kind.id(); }
    @Override public int reading(GeneratorMenu.Reading metric) {
        return switch (metric) {
            case ENERGY -> machine.energy;
            case TIER -> Math.max(sourceTier(),sinkTier());
            case EXTERNAL_STEAM -> kind==STEAM_REPRESSURIZER && !SteamProvider.ID.isEmpty() ? 1 : 0;
            case CAPACITY -> kind==CONDENSER ? 100000 : 32000;
            case INPUT -> machine.input.amount();
            case OUTPUT -> machine.output.amount();
            case INPUT_ID -> GeneratorMenu.encode(machine.input.fluidId());
            case OUTPUT_ID -> GeneratorMenu.encode(kind==STEAM_GENERATOR ? machine.emitted : machine.output.fluidId());
            case ACTIVE -> (kind==SOLAR_DISTILLER ? sunlight && machine.input.amount()>0
                    && machine.output.amount()<machine.output.capacity : machine.active) ? 1 : 0;
            case HEAT -> switch (kind) {
                case STEAM_GENERATOR -> received;
                case FLUID_HEAT_GENERATOR -> transmissionTick+1>=level.getGameTime() ? transmitted : 0;
                default -> machine.heat;
            };
            case RATE -> kind==STEAM_KINETIC_GENERATOR ? generatedKU : machine.rate;
            case MAXIMUM -> kind==FERMENTER ? SteamMachine.fermentationHeat() : machine.thermalOutput();
            case TEMPERATURE -> Math.round(machine.boiler.temperature()*10);
            case PRESSURE -> machine.boiler.pressure();
            case FLOW -> machine.boiler.flow();
            case SCALE -> machine.boiler.scale();
            case PROGRESS -> machine.progress;
            case VENTING -> machine.venting ? 1 : 0;
            case THROTTLED -> machine.throttled ? 1 : 0;
            case BLOCKED_BY_WATER -> machine.blockedByWater ? 1 : 0;
            case TURBINE -> kind==STEAM_KINETIC_GENERATOR && canPlaceItem(4,getItem(4)) ? 1 : 0;
            default -> 0;
        };
    }
    @Override public boolean adjustBoiler(GeneratorLayout.Adjustment control) {
        if (kind!=STEAM_GENERATOR || level==null || level.isClientSide() || isRemoved()) return false;
        var boiler=machine.boiler;
        if (control.pressure()) boiler.pressure(boiler.pressure()+control.change());
        else boiler.flow(boiler.flow()+control.change());
        setChanged();
        return true;
    }
    private final SteamMachine machine;
    private final NativeTank input, output;

    @Override public NativeTank nativeTank() { return input; }
    @Override public NativeTank secondaryTank() { return output; }
    private boolean exchanging() { return input.pending() || output != null && output.pending(); }
    private final Type kind;
    private final Random random = new Random();

    SteamEntity(BlockPos pos, BlockState state) {
        super(SteamContent.machine.get(), pos, state, 1);
        kind = ((SteamBlock)state.getBlock()).type;
        machine = new SteamMachine(kind);
        input = new NativeTank(this,machine.input,side -> side != null,side -> false,machine::accepts);
        output = kind.output == 0 ? null : new NativeTank(this,machine.output,
                side -> side != null && kind == STEAM_KINETIC_GENERATOR,side -> side != null,
                id -> WATER.equals(id) || DISTILLED.equals(id));
        if (kind == STEAM_KINETIC_GENERATOR) machine.timer = random.nextInt(20);
    }
    @Override public int sourceTier() { return kind == SEMIFLUID_GENERATOR ? 1 : -1; }
    @Override public int availableEu() { return kind == SEMIFLUID_GENERATOR ? machine.energy : 0; }
    @Override public void extractEu(int amount) {
        if (amount < 0 || amount > availableEu()) throw new IllegalArgumentException();
        machine.energy -= amount;
        setChanged();
    }
    @Override public int sinkTier() { return kind!=CONDENSER ? -1 :
            key(getItem(8)).equals("ic2:transformer_upgrade") ? 3+Math.min(64,getItem(8).getCount()) : 3; }
    @Override public int demandedEu() { return kind == CONDENSER ? 100000 - machine.energy : 0; }
    @Override public void insertEu(int amount) {
        if (amount < 0 || amount > demandedEu()) throw new IllegalArgumentException();
        machine.energy += amount;
        setChanged();
    }
    @Override public int drawKinetic(Side side, int amount, boolean simulate) {
        if (!isTurbine() || level == null || turbineTick != level.getGameTime()
                || !side.name().equals(facing().name())) return 0;
        int taken = machine.takeKinetic(amount, simulate);
        if (!simulate && taken > 0) setChanged();
        return taken;
    }
    @Override public int maxHeat(Side side) {
        return kind==FLUID_HEAT_GENERATOR && side.name().equals(facing().name()) ?
                Math.max(machine.thermalOutput(),machine.heat) : 0;
    }
    @Override public int drawHeat(Side side,int amount) { return drawHeat(Math.min(maxHeat(side),amount)); }
    @Override public int drawHeat(int amount) {
        if (kind != FLUID_HEAT_GENERATOR) return 0;
        int taken = Math.clamp(amount, 0, machine.heat);
        if (taken > 0) {
            long tick=level.getGameTime();
            if (transmissionTick!=tick) { transmitted=0; transmissionTick=tick; }
            transmitted+=taken;
            machine.heat -= taken;
            setChanged();
        }
        return taken;
    }
    @Override public String fluidId() { return machine.fluidId(); }
    @Override public long fill(String id, long amount, boolean simulate) {
        if (exchanging() || isRemoved()) return 0;
        long added = machine.fill(id, amount, simulate);
        if (!simulate && added > 0) setChanged();
        return added;
    }
    @Override public long drain(String id, long amount, boolean simulate) {
        if (exchanging() || isRemoved()) return 0;
        long removed = machine.drain(id, amount, simulate);
        if (!simulate && removed > 0) setChanged();
        return removed;
    }
    @Override public int getMaxStackSize(ItemStack stack) {
        return kind==CONDENSER && key(stack).equals("ic2:heat_vent") ? 1 : super.getMaxStackSize(stack);
    }
    private void upgrades() {
        switch (kind) {
            case SOLAR_DISTILLER, FERMENTER -> { operate(4); operate(5); }
            case STEAM_KINETIC_GENERATOR -> operate(5);
            case CONDENSER -> operate(8);
            default -> {}
        }
    }
    private void loadCells() {
        if (canPlaceItem(0,getItem(0))) FluidSlots.process(this,0,false,machine.input);
    }
    private void fillCells() {
        if ((kind==FERMENTER ? BIOGAS : DISTILLED).equals(machine.output.fluidId()))
            FluidSlots.process(this,2,true,machine.output);
    }
    private Direction facing() { return getBlockState().getValue(((SteamBlock)getBlockState().getBlock()).facing()); }
    private int heatInput() {
        int requested = machine.heatDemand();
        if (requested == 0) return 0;
        int received = 0;
        for (Direction side : Direction.values()) {
            if (kind == FERMENTER && side != facing()) continue;
            BlockPos pos = worldPosition.relative(side);
            if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof HeatSource source)) continue;
            received += Math.clamp(source.drawHeat(Side.valueOf(side.getOpposite().name()),requested - received), 0, requested - received);
            if (received == requested) break;
        }
        return received;
    }

    private int distribute(String fluid, int amount, boolean cascading) {
        int remaining = amount;
        // IC2 probes adjacent machines in face order, even when a turbine and condenser compete.
        for (Direction side : Direction.values()) {
            BlockPos pos = worldPosition.relative(side);
            if (!level.hasChunkAt(pos)) continue;
            var neighbor = level.getBlockEntity(pos);
            if (!(neighbor instanceof FluidPort target)) {
                if (neighbor != null && kind == STEAM_GENERATOR)
                    remaining -= ExternalTank.emit(this,side,fluid,remaining);
                if (remaining == 0) break;
                continue;
            }
            if (!ic2.port.transport.TransportContent.open(target, side.getOpposite())) continue;
            if (kind == STEAM_KINETIC_GENERATOR) {
                if (!(target instanceof SteamEntity downstream) || downstream.kind!=CONDENSER
                        && !(cascading && downstream.kind==STEAM_KINETIC_GENERATOR)) continue;
            }
            remaining -= Math.clamp(target.fill(fluid, remaining, false), 0, remaining);
            if (remaining == 0) break;
        }
        return amount - remaining;
    }
    private int ambient() {
        var pos = worldPosition;
        return SteamMachine.ambient(level.getBiome(pos.getX(), pos.getY(), pos.getZ()).value().getBaseTemperature());
    }
    private boolean sunny() { return GeneratorEntity.skyLight(level,worldPosition.above())>.5; }
    private void turbine() {
        var rotor = getItem(4);
        machine.turbine(!rotor.isEmpty() && rotor.getItem() == SteamContent.turbine.get(), this::distribute, random);
        if (machine.wear > 0) {
            int damage = rotor.getDamageValue() + machine.wear;
            if (damage >= rotor.getMaxDamage()) setItem(4, ItemStack.EMPTY);
            else rotor.setDamageValue(damage);
        }
    }
    void tick() {
        if (exchanging()) return;
        int progress=machine.progress, energy=machine.energy, heat=machine.heat;
        int input=machine.input.amount(), output=machine.output.amount(), timer=machine.timer, fuel=machine.fuel;
        switch (kind) {
            case STEAM_GENERATOR -> {
                float old = machine.boiler.temperature();
                int scale = machine.boiler.scale();
                received=heatInput();
                machine.boil(received, ambient(), this::distribute, random);
                // A blocked outlet can return all water but still leave mineral scale.
                if (old != machine.boiler.temperature() || scale != machine.boiler.scale()) setChanged();
            }
            case STEAM_KINETIC_GENERATOR -> {
                turbine();
                generatedKU = machine.kinetic;
                turbineTick = level.getGameTime();
            }
            case CONDENSER -> {
                fillCells();
                int count = 0;
                for (int slot = 4; slot < 8; slot++) if (canPlaceItem(slot,getItem(slot))) count++;
                machine.energy+=EnergizedItem.transfer(getItem(0),sinkTier(),demandedEu(),true);
                machine.condense(count);
                EnergyNetwork.enqueue(level,worldPosition,this);
            }
            case SOLAR_DISTILLER -> {
                loadCells();
                if (Math.floorMod(level.getGameTime()+worldPosition.hashCode(),distillationInterval(ambient()))==0) {
                    sunlight=sunny();
                    machine.distill(sunlight);
                }
                fillCells();
            }
            case STEAM_REPRESSURIZER -> {
                String steam=SteamProvider.ID;
                // An older c:steam output may still be extracted before switching providers.
                boolean ready=!steam.isEmpty() && (machine.output.amount()==0 || steam.equals(machine.fluidId()));
                machine.repressurize(ready ? heatInput() : 0,steam);
            }
            case FERMENTER -> {
                loadCells();
                fillCells();
                if (machine.progress >= fertilizerInterval()) {
                    var fertilizer = stack("ic2:fertilizer", 1);
                    if (!fits(8, fertilizer)) { machine.active = false; break; }
                    add(8, fertilizer);
                    machine.progress = 0;
                }
                machine.ferment(heatInput());
            }
            case FLUID_HEAT_GENERATOR -> { machine.generateHeat(); loadCells(); }
            case SEMIFLUID_GENERATOR -> {
                machine.generateEu();
                loadCells();
                machine.energy-=EnergizedItem.transfer(getItem(8),sourceTier(),machine.energy,false);
                if (machine.energy > 0) EnergyNetwork.enqueue(level, worldPosition, this);
            }
        }
        upgrades();
        if (machine.explosion > 0 && level instanceof ServerLevel server) {
            boolean rupture = machine.explosion > 1;
            if (rupture) server.removeBlock(worldPosition, false);
            ic2.port.explosion.Explosions.heat(server,worldPosition,machine.explosion);
            if (isRemoved()) return;
        }
        if (getBlockState().getValue(LIT) != machine.active)
            level.setBlock(worldPosition, getBlockState().setValue(LIT, machine.active), Block.UPDATE_CLIENTS);
        if (progress!=machine.progress || energy!=machine.energy || heat!=machine.heat
                || input!=machine.input.amount() || output!=machine.output.amount()
                || timer!=machine.timer || fuel!=machine.fuel) setChanged();
    }
    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        EnergyNetwork.saveLoss(out, outputLoss);
        out.putString("in", input.savedFluidId());
        out.putInt("amount", input.savedAmount());
        out.putString("out", output == null ? "" : output.savedFluidId());
        out.putInt("stored", output == null ? 0 : output.savedAmount());
        out.putInt("timer", machine.timer);
        if (kind == STEAM_KINETIC_GENERATOR) {
            out.putBoolean("waterBlocked",machine.blockedByWater);
            out.putBoolean("throttled",machine.throttled);
            out.putBoolean("venting",machine.venting);
        }
        out.putInt("progress", machine.progress);
        out.putInt("energy", machine.energy);
        out.putInt("heat", machine.heat);
        out.putInt("fuel", machine.fuel);
        out.putInt("rate", machine.rate);
        out.putFloat("temperature", machine.boiler.temperature());
        out.putInt("pressure", machine.boiler.pressure());
        out.putInt("flow", machine.boiler.flow());
        out.putInt("scale", machine.boiler.scale());
    }
    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        EnergyNetwork.loadLoss(in, outputLoss);
        if (!exchanging()) machine.restoreTanks(in.getStringOr("in",""),in.getIntOr("amount",0),
                in.getStringOr("out",""),in.getIntOr("stored",0));
        if (kind==SOLAR_DISTILLER && level!=null) sunlight=sunny();
        machine.timer = Math.clamp(in.getIntOr("timer", machine.timer),0,20);
        int progress = Math.max(0,in.getIntOr("progress",0));
        machine.progress = switch (kind) {
            case STEAM_KINETIC_GENERATOR -> progress;
            case FERMENTER -> Math.min(progress,Math.max(100000,fertilizerInterval()));
            default -> Math.min(progress,100000);
        };
        if (kind == STEAM_KINETIC_GENERATOR) {
            machine.blockedByWater = machine.output.amount()==machine.output.capacity
                    && in.getBooleanOr("waterBlocked",false);
            machine.throttled = in.getBooleanOr("throttled",false);
            machine.venting = in.getBooleanOr("venting",false);
        }
        machine.energy = Math.clamp(in.getIntOr("energy", 0), 0, kind == CONDENSER ? 100000 : 32000);
        machine.heat = Math.max(0, in.getIntOr("heat", 0));
        machine.fuel = Math.max(0, in.getIntOr("fuel", 0));
        machine.rate = Math.max(0, in.getIntOr("rate", 0));
        machine.boiler.restore(in.getFloatOr("temperature", 0), in.getIntOr("pressure", 0),
                in.getIntOr("flow", 0), in.getIntOr("scale", 0));
    }
}
