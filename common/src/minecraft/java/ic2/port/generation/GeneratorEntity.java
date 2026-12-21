package ic2.port.generation;

import ic2.api.energy.*;
import ic2.api.transport.FluidPort;
import ic2.port.transport.NativeTank;
import ic2.port.EnergyNetwork;
import ic2.port.config.ExperimentalConfig;
import ic2.port.transport.FluidSlots;
import ic2.port.energy.EnergizedItem;
import ic2.port.energy.EnergyGrid;
import ic2.port.steam.SteamContent;
import ic2.port.logic.Machine;
import ic2.port.rotors.RotorMotion;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import static ic2.port.generation.Generation.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

public final class GeneratorEntity extends GeneratorInventory implements EnergyNode, HeatSource, KineticSource, FluidPort, NativeTank.Owner, EnergyLoss.Owner, EnergyGrid.PacketLimits {
    private final EnergyLoss outputLoss = new EnergyLoss();
    @Override public EnergyLoss outputLoss() { return outputLoss; }

    private final Generation kind;
    private final ActivityMeter activity;
    private final TurbineOutput turbine;
    private boolean steamMode;
    private final NativeTank inlet, outlet;
    @Override public NativeTank nativeTank() { return inlet; }
    @Override public NativeTank secondaryTank() { return outlet; }
    private boolean exchanging() { return inlet != null && inlet.pending() || outlet != null && outlet.pending(); }
    private static final WeakHashMap<Level, Wind> WIND = new WeakHashMap<>();
    private int eu, ku, heat, fuel, fluid, output, residualHeat, clicks, surroundings, waterRate = 1;
    private double remainder;
    private long lastSample = -1, lastDraw = -1;
    private int drawn, fullFuel, windGauge, transmitted, lastTransmitted, reserve;
    private boolean burning;
    private RotorMotion motion = RotorMotion.EMPTY;
    private long heatTick=Long.MIN_VALUE;
    private double production, maximum;
    private boolean sunlight, oldCoolant;
    private String stirlingIn() { return oldCoolant ? "ic2:coolant" : "minecraft:water"; }
    private String stirlingOut() { return oldCoolant ? "ic2:hot_coolant" : "ic2:hot_water"; }
    @Override public String generatorName() { return kind.id(); }
    @Override public int reading(GeneratorMenu.Reading metric) {
        return switch (metric) {
            case ENERGY -> eu;
            case CAPACITY -> capacity();
            case INPUT -> fluid;
            case OUTPUT -> output;
            case INPUT_ID -> GeneratorMenu.encode(kind==GEO_GENERATOR ? (fluid>0 ? "minecraft:lava" : "") : stirlingIn());
            case TIER -> Math.max(sourceTier(),sinkTier());
            case OUTPUT_ID -> GeneratorMenu.encode(stirlingOut());
            case FUEL -> fuel;
            case FULL_FUEL -> kind==WATER_GENERATOR ? 2000 : fullFuel;
            case ACTIVE -> (kind==SOLAR_GENERATOR ? sunlight : kind==WIND_GENERATOR ? production>0
                    : getBlockState().getValue(LIT)) ? 1 : 0;
            case RATE -> (int)Math.round(production*10);
            case PROGRESS -> windGauge;
            case MAXIMUM -> switch (kind) {
                case SOLID_HEAT_GENERATOR -> (int)Math.round(20*kind.multiplier("solid"));
                case RT_HEAT_GENERATOR -> kind.isotope(parts(6,"ic2:rtg_pellet"));
                case ELECTRIC_KINETIC_GENERATOR -> parts(10,"ic2:electric_motor")*100;
                default -> (int)Math.round(maximum*10);
            };
            case HEAT -> {
                long tick=level.getGameTime();
                if (kind==ELECTRIC_KINETIC_GENERATOR) yield tick-lastDraw<=1 ? drawn : 0;
                yield tick==heatTick ? transmitted : tick==heatTick+1 ? lastTransmitted : 0;
            }
            default -> 0;
        };
    }

    GeneratorEntity(BlockPos pos, BlockState state) {
        super(GeneratorContent.type.get(),pos,state,kindOf(state) == ELECTRIC_KINETIC_GENERATOR ? 2 : 1);
        kind = kindOf(state);
        activity = ActivityMeter.forGenerator(kind);
        turbine = kind == KINETIC_GENERATOR ? new TurbineOutput() : null;
        boolean geo = kind == GEO_GENERATOR;
        boolean stirling = kind == STIRLING_KINETIC_GENERATOR;
        inlet = !geo && !stirling ? null : new NativeTank(this,
                new NativeTank.Contents(geo ? 8000 : 2000,() -> geo ? "minecraft:lava" : stirlingIn(),
                        () -> fluid,(id,amount) -> fluid=amount),
                side -> side != null,side -> false,
                id -> geo ? "minecraft:lava".equals(id) : !oldCoolant && "minecraft:water".equals(id));
        outlet = !stirling ? null : new NativeTank(this,
                new NativeTank.Contents(2000,this::stirlingOut,() -> output,(id,amount) -> output=amount),
                side -> false,side -> side != null,id -> false);
        if (mill()) motion=RotorMotion.mill(0,0,0);
    }
    private static Generation kindOf(BlockState state) {
        return ((GeneratorContent.GeneratorBlock)state.getBlock()).kind;
    }
    private boolean mill() { return kind==WIND_GENERATOR || kind==WATER_GENERATOR; }
    public RotorMotion rotorMotion() { return motion; }

    private void updateMill() {
        if (!mill()) return;
        boolean wind=kind==WIND_GENERATOR;
        var next=motion.updateMill(wind ? production>0 : fuel>0,wind ? 0 : surroundings,level.getGameTime());
        if (motion==next) return;
        motion=next;
        setChanged();
        level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return mill() ? ClientboundBlockEntityDataPacket.create(this) : null;
    }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var data=new CompoundTag();
        if (mill()) {
            data.putLong("ic2RotorEpoch",motion.tick());
            data.putFloat("ic2RotorAngle",motion.angle());
            data.putFloat("ic2RotorSpeed",motion.speed());
        }
        return data;
    }
    private Direction facing() { return getBlockState().getValue(FACING); }
    private boolean usesRods() { return kind == RT_GENERATOR || kind == RT_HEAT_GENERATOR; }
    private boolean hasBattery() {
        return switch (kind) {
            case SOLAR_GENERATOR, WIND_GENERATOR, GEO_GENERATOR, WATER_GENERATOR, ELECTRIC_KINETIC_GENERATOR, RT_GENERATOR -> true;
            default -> false;
        };
    }
    private int battery() { return kind == ELECTRIC_KINETIC_GENERATOR ? 10 : 8; }
    @Override public int getMaxStackSize(ItemStack item) {
        if (usesRods() && key(item).equals("ic2:rtg_pellet")
                || kind==ELECTRIC_KINETIC_GENERATOR && key(item).equals("ic2:electric_motor")) return 1;
        return super.getMaxStackSize(item);
    }
    private int parts(int count, String id) {
        int n = 0;
        for (int i=0; i<count; i++) if (key(getItem(i)).equals(id)) n++;
        return n;
    }
    void turn(Player player) {
        if (player.isSpectator()) return;
        int next = kind.crank(ku, clicks, player.getFoodData().getFoodLevel());
        if (next > ku) {
            ku = next;
            clicks++;
            player.causeFoodExhaustion(.25f);
            setChanged();
        }
    }
    Component status() {
        return getDefaultName().copy().append((kind.electric() ? " · " + eu + "/" + kind.capacity + " EU" : "")
                + (kind.rotor() ? " · " + ku + " KU" : "") + (heat > 0 ? " · " + heat + " HU" : "")
                + (fluid + output > 0 ? " · " + fluid + "/" + output + " mB" : ""));
    }
    private void loadContainer() {
        if (kind == STIRLING_KINETIC_GENERATOR && output > 0 && canPlaceItem(2,getItem(2)))
            output -= FluidSlots.exchange(this,2,3,true,stirlingOut(),output);
        if (!canPlaceItem(0,getItem(0))) return;
        String empty=key(getItem(0)).endsWith("bucket") ? "minecraft:bucket" : "ic2:fluid_cell";
        switch (kind) {
            case GEO_GENERATOR -> {
                // An empty by-tank input accepts any filled container. The tank itself accepts only lava.
                fluid += FluidSlots.exchange(this,0,1,false,"minecraft:lava",8000-fluid);
            }
            case WATER_GENERATOR -> {
                // Both IC2 fluid cells and buckets have a container item in Experimental.
                // InvSlotConsumable only consumes one if there is room to return it in situ.
                if ((fuel == 0 || waterRate == 1) && fuel <= 1500 && swap(0,0,empty)) {
                    waterRate = 1;
                    fuel += 500;
                }
            }
            case STIRLING_KINETIC_GENERATOR -> {
                fluid += FluidSlots.exchange(this,0,1,false,stirlingIn(),2000-fluid);
            }
            default -> {}
        }
    }

    private static final class Wind {
        long sample = -1;
        int speed;
        Wind(Level level) { speed = 5 + level.getRandom().nextInt(20); }
        double at(Level level, double y) {
            long tick = level.getGameTime()/128;
            if (sample != tick) {
                sample = tick;
                if (level.getRandom().nextInt(100) < 10-Math.max(0,speed-20)) speed++;
                else if (level.getRandom().nextInt(100) < 10-Math.max(0,10-speed)) speed--;
            }
            return speed * 2.4 * windFactor(y,level.getSeaLevel(),level.getMaxY()+1)
                    * (level.isThundering() ? 1.5 : level.isRaining() ? 1.25 : 1);
        }
    }
    public static double windAt(Level level, BlockPos pos) {
        return windAt(level, pos.getY());
    }
    public static double windAt(Level level, double y) {
        return WIND.computeIfAbsent(level,Wind::new).at(level,y);
    }
    public int windObstructions() { return kind == WIND_GENERATOR ? surroundings : 0; }
    /** Sunlight shared with the distiller. The original SANDY biome group ignores rain. */
    public static double skyLight(Level level, BlockPos pos) {
        if (!level.dimensionType().hasSkyLight()) return 0;
        double angle=Math.floorMod(level.getOverworldClockTime(),24000)/24000.0-.25;
        if (angle<0) angle++;
        angle=(2*angle+.5-Math.cos(Math.PI*angle)*.5)/3;
        double brightness=Math.clamp(Math.cos(2*Math.PI*angle)*2+.2,0,1);
        var biome=level.getBiome(pos.getX(),pos.getY(),pos.getZ());
        if (!biome.is(Biomes.DESERT) && !biome.is(BiomeTags.IS_BEACH))
            brightness*=(1-level.getRainLevel(1)*.3125)*(1-level.getThunderLevel(1)*.3125);
        return brightness*level.getBrightness(LightLayer.SKY,pos)/15.0;
    }
    private double environmental(Level level, BlockPos pos) {
        if (kind==SOLAR_GENERATOR) {
            if (lastSample<0 || level.getGameTime()-lastSample>=128) {
                double light=skyLight(level,pos.above());
                sunlight=light>0;
                production=kind.multiplier("solar")*light;
                lastSample=level.getGameTime();
            }
            return production;
        }
        boolean water = kind == WATER_GENERATOR;
        if (lastSample < 0 || level.getGameTime()-lastSample >= 128) {
            surroundings = 0;
            int r = water ? 1 : 4, h = water ? 1 : 3;
            for (var other : BlockPos.betweenClosed(pos.offset(-r,-h,-r),pos.offset(r,h,r))) {
                if (pos.equals(other)) continue;
                if (!level.isLoaded(other)) { if (!water) surroundings++; continue; }
                if (water ? level.getFluidState(other).is(FluidTags.WATER) : !level.isEmptyBlock(other)) surroundings++;
            }
            lastSample = level.getGameTime();
        }
        if (water) return Math.round(surroundings*kind.multiplier("water"))/100.0;
        double wind=windAt(level,pos)*(1-surroundings/567.0);
        windGauge=Math.clamp(Math.round((wind/54.0-1)*1000),0,1000);
        return wind * kind.multiplier("wind") * .1;
    }
    private BlockEntity neighbor() {
        var other = worldPosition.relative(facing());
        return level.isLoaded(other) ? level.getBlockEntity(other) : null;
    }
    private int getHeat(int max) {
        if (kind==STIRLING_KINETIC_GENERATOR) {
            int left=max;
            for (var direction:Direction.values()) {
                if (direction==facing()) continue;
                var other=worldPosition.relative(direction);
                if (!level.isLoaded(other) || !(level.getBlockEntity(other) instanceof HeatSource source)) continue;
                var outputFace=Side.valueOf(direction.getOpposite().name());
                left-=Math.clamp(source.drawHeat(outputFace,left),0,left);
                if (left==0) break;
            }
            return max-left;
        }
        if (!(neighbor() instanceof HeatSource source)) return 0;
        var outputFace=Side.valueOf(facing().getOpposite().name());
        return Math.clamp(source.drawHeat(outputFace,max),0,max);
    }
    private boolean converter() { return kind == KINETIC_GENERATOR || kind == STIRLING_GENERATOR; }
    /** Conversion generators offer one packet sized to their actual input. Keep the old
     * buffer for small loads and already converted EU, including after an input disconnect. */
    private int capacity() {
        if (!converter()) return kind.capacity;
        return Math.max(kind.capacity,Math.max(eu,(int)Math.ceil(maximum)));
    }
    private void generate(double amount) {
        remainder += amount;
        int full = (int)(remainder + 1e-9);
        remainder = Math.max(0, remainder-full);
        eu += Math.min(capacity() - eu, full);
    }
    private void convert(double factor, boolean kinetic) {
        if (!(factor > 0) || !Double.isFinite(factor)) return;
        var source = neighbor();
        var side = Side.valueOf(facing().getOpposite().name());
        if (kinetic && SteamContent.isTurbine(source)) {
            steamMode = true;
            return; // The turbine can still be waiting for its block tick.
        }
        if (kinetic && source instanceof KineticSource motor)
            maximum = Math.max(0,motor.drawKinetic(side,Integer.MAX_VALUE,true))*factor;
        else if (!kinetic && source instanceof HeatSource heater)
            maximum = Math.max(0,heater.maxHeat(side))*factor;
        else return;
        int free = (int)((capacity() - eu - remainder) / factor);
        if (free <= 0) return;
        int units = kinetic ? ((KineticSource)source).drawKinetic(side,free,false)
                : ((HeatSource)source).drawHeat(side,free);
        production = Math.clamp(units,0,free)*factor;
        generate(production);
    }
    private void solidHeat() {
        // IC2 has two buffers. Only the exposed one is limited to one tick of heat.
        // Once a fuel is lit it burns to completion, even with no consumer attached.
        burning=false;
        int dose=reading(GeneratorMenu.Reading.MAXIMUM);
        if (dose<=0) return;
        int exposed=Math.min(reserve,Math.max(0,dose-heat));
        heat+=exposed;
        reserve-=exposed;
        var ashes=stack("ic2:ashes",1);
        if (fuel==0 && heat==0 && fits(1,ashes)) {
            var item=getItem(0);
            int ticks=fuelTime(item)/4;
            if (ticks<=0) return;
            String empty=Machine.fuelReturn(key(item));
            if (empty.isEmpty()) removeItem(0,1);
            else if (item.getCount()==1) setItem(0,stack(empty,1));
            else return;
            fullFuel=fuel=ticks;
        }
        if (fuel==0) return;
        burning=true;
        reserve=Math.clamp((long)reserve+dose,0,Integer.MAX_VALUE);
        if (--fuel==0 && level.getRandom().nextBoolean() && fits(1,ashes)) add(1,ashes);
    }
    private void work(Level level, BlockPos pos) {
        if (kind!=SOLAR_GENERATOR) production=0;
        maximum=0;
        clicks=0;
        if (kind==SOLAR_GENERATOR || kind==WIND_GENERATOR) {
            production=environmental(level,pos);
            if (eu<kind.capacity) generate(production);
            return;
        }
        if (kind == WATER_GENERATOR || kind == STIRLING_KINETIC_GENERATOR) loadContainer();
        if (kind==WATER_GENERATOR) {
            double passive=environmental(level,pos);
            if (eu<kind.capacity) {
                if (fuel>0) { fuel--; generate(waterRate); }
                else generate(passive);
            }
            return;
        }
        if (eu >= kind.capacity && kind.electric() && !converter() && kind != ELECTRIC_KINETIC_GENERATOR) return;
        switch (kind) {
            case GEO_GENERATOR -> {
                int dose = (int)Math.round(20 * kind.multiplier("geothermal"));
                if (dose>0 && fluid>=2 && kind.capacity-eu>=dose) { fluid-=2; generate(dose); }
            }
            case RT_GENERATOR -> generate(kind.isotope(parts(6,"ic2:rtg_pellet")));
            case CREATIVE_GENERATOR -> eu = kind.capacity;
            case RT_HEAT_GENERATOR -> heat = kind.isotope(parts(6,"ic2:rtg_pellet"));
            case SOLID_HEAT_GENERATOR -> solidHeat();
            case KINETIC_GENERATOR -> convert(.25 * kind.multiplier("Kinetic"),true);
            case STIRLING_GENERATOR -> convert(.5 * kind.multiplier("Stirling"),false);
            case ELECTRIC_KINETIC_GENERATOR -> {
                double factor = 4*kind.multiplier("electric");
                if (factor <= 0) return;
                int cost = Math.min(eu, (int)((1000-ku)/factor));
                eu -= cost;
                ku += (int)(cost*factor);
            }
            case STIRLING_KINETIC_GENERATOR -> {
                if (heat < 1000) heat += getHeat(1000-heat);
                // Old 26.4 worlds may still contain coolant. Finish that batch before taking water.
                if (oldCoolant && fluid==0 && output==0) { oldCoolant=false; residualHeat=0; setChanged(); }
                int unitCost=oldCoolant ? 20 : ic2.port.reactor.CoolantCircuit.waterHeat();
                int canHeat = Math.min(fluid, 2000-output) * unitCost - residualHeat;
                int units = Math.min(heat/4,Math.min((2000-ku)/12,canHeat));
                if (units <= 0) return;
                heat -= units*4;
                ku += units*12;
                residualHeat += units;
                fluid -= residualHeat/unitCost;
                output += residualHeat/unitCost;
                residualHeat %= unitCost;
            }
            default -> {}
        }
    }
    static void tick(Level level, BlockPos pos, BlockState state, GeneratorEntity unit) {
        if (unit.exchanging()) return;
        int oldEU = unit.eu, oldHeat = unit.heat, oldKU = unit.ku, oldFuel = unit.fuel, oldFluid = unit.fluid;
        double fraction = unit.remainder;
        unit.steamMode = false;
        unit.work(level,pos);
        unit.updateMill();
        if (unit.kind==STIRLING_KINETIC_GENERATOR) for (int slot=4;slot<=6;slot++) unit.operate(slot);
        // Like TileEntityGeoGenerator, process the container after this tick's generation.
        if (unit.kind==GEO_GENERATOR) unit.loadContainer();
        boolean active = unit.kind==SOLID_HEAT_GENERATOR ? unit.burning :
                oldEU != unit.eu || unit.heat > 0 || unit.ku > 0 || unit.remainder != fraction;
        if (unit.activity != null) {
            // Match the old gainEnergy() result for the indicator. Passive water only
            // completes a conversion on a whole EU, not every time the fraction changes.
            boolean producing = switch (unit.kind) {
                case SOLAR_GENERATOR -> unit.sunlight;
                case WIND_GENERATOR -> unit.production > 0
                        && unit.kind.capacity - oldEU - fraction >= unit.production;
                case WATER_GENERATOR -> oldFuel > 0 || unit.fuel > 0 || unit.eu > oldEU;
                case RT_GENERATOR -> unit.parts(6,"ic2:rtg_pellet") > 0;
                default -> throw new IllegalStateException(unit.kind.name());
            };
            active = unit.activity.tick(state.getValue(LIT),producing);
        }
        if (!unit.steamMode && active != state.getValue(LIT)) level.setBlock(pos,state.setValue(LIT,active),Block.UPDATE_CLIENTS);
        if (unit.kind.electric()) {
            boolean discharge = unit.kind == ELECTRIC_KINETIC_GENERATOR;
            int energy = discharge ? unit.kind.capacity-unit.eu : unit.eu;
            int moved = unit.hasBattery() ? EnergizedItem.transfer(unit.getItem(unit.battery()), Math.max(unit.sourceTier(),unit.sinkTier()), energy,discharge) : 0;
            if (moved > 0) {
                unit.eu += discharge ? moved : -moved;
                unit.setChanged();
            }
            EnergyNetwork.enqueue(level,pos,unit);
        }
        if (oldEU != unit.eu || oldHeat != unit.heat || oldKU != unit.ku || oldFuel != unit.fuel
                || oldFluid != unit.fluid || fraction != unit.remainder) unit.setChanged();
    }
    /** End-of-tick sampling makes the result independent of block placement and load order. */
    public void prepareTurbine() {
        if (turbine == null) return;
        int oldDelay = turbine.delay();
        boolean pending = turbine.queued() > 0;
        if (steamMode) {
            var rotor = neighbor();
            if (SteamContent.isTurbine(rotor) && rotor instanceof KineticSource source) {
                var side = Side.valueOf(facing().getOpposite().name());
                int units = Math.max(0,source.drawKinetic(side,Integer.MAX_VALUE,false));
                maximum = units * (.25 * kind.multiplier("Kinetic"));
            }
        }
        turbine.start(steamMode ? maximum : 0, remainder, eu);
        if (oldDelay != turbine.delay() || pending) setChanged();
    }

    public void finishTurbine() {
        if (turbine == null) return;
        if (steamMode) {
            production = turbine.production();
            boolean active = maximum > 0;
            BlockState state = getBlockState();
            if (!isRemoved() && active != state.getValue(LIT))
                level.setBlock(worldPosition,state.setValue(LIT,active),Block.UPDATE_CLIENTS);
        }
        double settled = turbine.finish(remainder);
        if (remainder != settled) { remainder = settled; setChanged(); }
    }

    @Override public int sourcePackets() {
        return turbine == null ? 1 : Math.max(1,turbine.count(eu));
    }
    @Override public int packetLimit(int index, int nominal) {
        return turbine == null ? nominal : turbine.limit(index,eu);
    }
    @Override public int sourceTier() {
        return switch (kind) {
            case CREATIVE_GENERATOR -> 5;
            case STIRLING_GENERATOR, KINETIC_GENERATOR -> Math.max(2, EnergyNode.tierFor(
                    Math.max(Math.max(eu,(int)Math.ceil(maximum)),turbine == null ? 0 : turbine.peak())));
            case ELECTRIC_KINETIC_GENERATOR -> -1;
            default -> kind.electric() ? 1 : -1;
        };
    }
    @Override public int sinkTier() { return kind == ELECTRIC_KINETIC_GENERATOR ? 4 : -1; }
    @Override public int demandedEu() { return sinkTier() >= 0 ? kind.capacity - eu : 0; }
    @Override public int availableEu() {
        return sourceTier() >= 0 ? eu + (turbine == null ? 0 : turbine.offered()) : 0;
    }
    @Override public boolean emitsTo(Side side) {
        // The conversion face takes HU or KU. EU may only leave through another face.
        return (kind!=STIRLING_GENERATOR && kind!=KINETIC_GENERATOR) || !side.name().equals(facing().name());
    }
    @Override public boolean acceptsFrom(Side side) { return !side.name().equals(facing().name()); }
    @Override public void insertEu(int amount) {
        if (amount < 0 || amount > demandedEu()) throw new IllegalArgumentException();
        eu += amount; setChanged();
    }
    @Override public void extractEu(int amount) {
        if (amount < 0 || amount > availableEu()) throw new IllegalArgumentException();
        int stored = Math.min(eu,amount);
        eu -= stored;
        if (amount > stored) turbine.draw(amount - stored);
        setChanged();
    }
    @Override public int drawKinetic(Side side,int amount,boolean simulate) {
        if (!kind.rotor() || amount <= 0 || level == null || level.isClientSide()) return 0;
        if (kind != MANUAL_KINETIC_GENERATOR && !side.name().equals(facing().name())) return 0;
        long tick = level.getGameTime();
        if (tick != lastDraw) { drawn=0; lastDraw=tick; }
        int limit = kind == ELECTRIC_KINETIC_GENERATOR ? parts(10,"ic2:electric_motor")*100 : kind==STIRLING_KINETIC_GENERATOR ? 2000 : 1000;
        int taken = Math.min(ku,Math.min(amount,Math.max(0,limit-drawn)));
        if (!simulate && taken > 0) { ku -= taken; drawn += taken; setChanged(); }
        return taken;
    }
    @Override public int maxHeat(Side side) {
        if (!side.name().equals(facing().name())) return 0;
        return switch (kind) {
            case SOLID_HEAT_GENERATOR, RT_HEAT_GENERATOR -> reading(GeneratorMenu.Reading.MAXIMUM);
            default -> 0;
        };
    }
    @Override public int drawHeat(Side side,int amount) { return drawHeat(Math.min(maxHeat(side),amount)); }
    @Override public int drawHeat(int amount) {
        if (kind != SOLID_HEAT_GENERATOR && kind != RT_HEAT_GENERATOR || amount <= 0) return 0;
        int used = Math.min(heat,amount);
        if (used > 0) {
            long tick=level.getGameTime();
            if (heatTick!=tick) { heatTick=tick; transmitted=0; }
            lastTransmitted=transmitted+=used;
            heat -= used;
            setChanged();
        }
        return used;
    }
    @Override public boolean hasFluidPort() { return kind == GEO_GENERATOR || kind == STIRLING_KINETIC_GENERATOR; }
    @Override public long fill(String id,long amount,boolean simulate) {
        if (isRemoved() || exchanging()) return 0;
        int capacity = switch (kind) {
            case GEO_GENERATOR -> id.equals("minecraft:lava") ? 8000 : 0;
            case STIRLING_KINETIC_GENERATOR -> !oldCoolant && "minecraft:water".equals(id) ? 2000 : 0;
            default -> 0;
        };
        int added = Math.clamp(amount,0,Math.max(0,capacity-fluid));
        if (!simulate && added > 0) { fluid += added; setChanged(); }
        return added;
    }
    @Override public long drain(String id,long amount,boolean simulate) {
        if (kind!=STIRLING_KINETIC_GENERATOR || !stirlingOut().equals(id) || isRemoved() || exchanging()) return 0;
        int removed = Math.clamp(amount,0,output);
        if (!simulate && removed > 0) { output -= removed; setChanged(); }
        return removed;
    }
    @Override public String fluidId() { return kind==STIRLING_KINETIC_GENERATOR && output>0 ? stirlingOut() : ""; }
    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        EnergyNetwork.saveLoss(out, outputLoss);
        if (mill()) {
            out.putLong("ic2RotorEpoch",motion.tick());
            out.putFloat("ic2RotorAngle",motion.angle());
            out.putFloat("ic2RotorSpeed",motion.speed());
        }
        out.putInt("ic2Energy",eu);
        if (turbine != null) {
            out.putInt("ic2TurbineDelay",turbine.delay());
            if (turbine.queued() > 0) out.putDouble("ic2NextPulse",turbine.queued());
        }
        if (converter() && eu > kind.capacity) out.putInt("ic2Packet",eu);
        out.putInt("ic2KU",ku);
        out.putInt("ic2Heat",heat);
        if (kind==SOLID_HEAT_GENERATOR) out.putInt("ic2HeatReserve",reserve);
        out.putInt("ic2Fuel",fuel);
        out.putInt("ic2FullFuel",fullFuel);
        out.putInt("ic2Rate",waterRate);
        out.putInt("ic2Fluid",fluid);
        out.putInt("ic2Output",output);
        out.putInt("ic2Residual",residualHeat);
        if (kind==STIRLING_KINETIC_GENERATOR) out.putBoolean("ic2StirlingWater",!oldCoolant);
        out.putDouble("ic2Fraction",remainder);
    }
    @Override protected void loadAdditional(ValueInput in) {
        if (mill()) {
            motion=RotorMotion.mill(in.getLongOr("ic2RotorEpoch",0),in.getFloatOr("ic2RotorAngle",0),
                    in.getFloatOr("ic2RotorSpeed",0));
            if (level!=null && level.isClientSide()) return;
        }
        super.loadAdditional(in);
        EnergyNetwork.loadLoss(in, outputLoss);
        if (turbine != null) turbine.restore(in.getIntOr("ic2TurbineDelay",2),in.getDoubleOr("ic2NextPulse",0));
        int limit = converter() ? Math.max(kind.capacity,in.getIntOr("ic2Packet",0)) : kind.capacity;
        eu = Math.clamp(in.getIntOr("ic2Energy",0),0,limit);
        ku = Math.clamp(in.getIntOr("ic2KU",0),0,kind == STIRLING_KINETIC_GENERATOR ? 2000 : 1000);
        heat = Math.clamp(in.getIntOr("ic2Heat",0),0,1000);
        if (kind==SOLID_HEAT_GENERATOR) reserve=Math.max(0,in.getIntOr("ic2HeatReserve",0));
        fuel = Math.clamp(in.getIntOr("ic2Fuel",0),0,kind==WATER_GENERATOR ? 2000 : 5000);
        fullFuel = Math.clamp(in.getIntOr("ic2FullFuel",fuel),fuel,5000);
        waterRate = Math.clamp(in.getIntOr("ic2Rate",1),1,2);
        if (!exchanging()) {
            fluid = Math.clamp(in.getIntOr("ic2Fluid",0),0,kind == GEO_GENERATOR ? 8000 : 2000);
            output = Math.clamp(in.getIntOr("ic2Output",0),0,2000);
            oldCoolant=kind==STIRLING_KINETIC_GENERATOR && (fluid>0 || output>0) && !in.getBooleanOr("ic2StirlingWater",false);
            residualHeat = Math.clamp(in.getIntOr("ic2Residual",0),0,oldCoolant ? 19 : ic2.port.reactor.CoolantCircuit.waterHeat()-1);
        }
        remainder = in.getDoubleOr("ic2Fraction",0);
        if (!(remainder >= 0 && remainder < 1)) remainder = 0;
    }
}
