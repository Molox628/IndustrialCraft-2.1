package ic2.port;

import ic2.api.energy.EnergyLoss;
import ic2.port.logic.Machine;
import ic2.port.transport.TankItem;
import ic2.port.logic.MachineCanner;
import ic2.port.transport.FluidSlots;
import net.minecraft.world.Container;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import dev.architectury.registry.menu.ExtendedMenuDataProvider;
import ic2.api.energy.HeatSource;
import ic2.api.energy.Side;
import ic2.api.transport.FluidPort;
import ic2.port.transport.NativeTank;
import ic2.port.energy.EnergizedItem;
import ic2.port.energy.PowerUnit;
import ic2.port.logic.MachineLayout;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/** One block owns its inventory, EU and running operation in the same chunk save. */
public class MachineEntity extends DispenserBlockEntity implements MachineContainers, WorldlyContainer,
        ExtendedMenuDataProvider<String>, FluidPort, NativeTank.Owner, HeatSource, ic2.api.energy.TeleporterStorage, EnergyLoss.Owner {
    private final NativeTank inlet, outlet;
    @Override public NativeTank nativeTank() { return inlet; }
    @Override public NativeTank secondaryTank() { return outlet; }

    private final EnergyLoss outputLoss = new EnergyLoss();
    @Override public EnergyLoss outputLoss() { return outputLoss; }

    final Machine machine;
    private int connectionDelay = 2;
    private boolean disabled;
    private int storageMode;
    private boolean storagePowered;
    private int fuelDuration, heatDrawn, lastHeatDrawn;

    @Override public boolean triggerEvent(int id, int data) {
        return ic2.port.audio.AudioContent.receive(level, worldPosition, getBlockState(), id, data)
                || super.triggerEvent(id, data);
    }

    void cycleStorageMode() {
        if (disabled || !machine.id().equals("batbox")) return;
        storageMode = (storageMode + 1) % 7;
        setChanged();
    }

    boolean storageOutput() {
        return PowerUnit.outputEnabled(storageMode, storagePowered, machine.energy(), machine.capacity(), 32);
    }

    protected MachineEntity(BlockPos pos, BlockState state) {
        super(IndustrialContent.machines.get(), pos, state);
        setItems(NonNullList.withSize(MachineLayout.SIZE, ItemStack.EMPTY));
        machine = new Machine(((MachineBlock) state.getBlock()).name);
        var canner = machine.canner();
        if (canner != null) {
            inlet = NativeTank.inlet(this,MachineCanner.CAPACITY,canner::inputId,canner::inputAmount,canner,
                    side -> side != null && !disabled,id -> id.length() <= 256);
            outlet = NativeTank.outlet(this,MachineCanner.CAPACITY,canner::outputAmount,canner,
                    side -> side != null && !disabled);
        } else {
            int capacity = machine.fillTank(Integer.MAX_VALUE,true);
            String fluid = machine.id().equals("blast_furnace") ? "ic2:air" : "minecraft:water";
            inlet = capacity == 0 ? null : new NativeTank(this,
                    new NativeTank.Contents(capacity,() -> fluid,machine::water,
                            (id,amount) -> machine.fillTank(amount-machine.water(),false)),
                    side -> side != null && !disabled,side -> false,fluid::equals);
            outlet = null;
        }
    }

    @Override protected Component getDefaultName() {
        return getBlockState().getBlock().getName();
    }

    Component status() {
        String detail = machine.duration() > 0 ? " · " + machine.progress() + "/" + machine.duration() + " t"
                : machine.id().equals("generator") ? " · " + machine.fuel() + " t" : "";
        var text = getDefaultName().copy().append(disabled ? " ⚠" :
                " · " + machine.energy() + "/" + machine.capacity() + " EU" + detail);
        if (machine.id().equals("batbox")) text.append(" · ").append(Component.translatable("ic2.storage.mode." + storageMode));
        if (machine.canner() != null) text.append(" · ").append(Component.translatable("gui.ic2.canner.mode." + machine.mode()));
        return text;
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        EnergyNetwork.saveLoss(out, outputLoss);
        out.putInt("ic2Version", 1);
        if (machine.isFurnace()) out.putDouble("ic2Xp",machine.experience());
        if (machine.id().equals("batbox")) out.putInt("ic2StorageMode", storageMode);
        if (machine.canner() != null) {
            var canner = machine.canner();
            out.putString("ic2InputFluid", canner.inputId());
            out.putInt("ic2InputAmount", canner.inputAmount());
            out.putString("ic2OutputFluid", canner.fluidId());
            out.putInt("ic2OutputAmount", canner.outputAmount());
        }
        out.putInt("ic2Heat", machine.heat());
        out.putInt("ic2Mode", machine.mode());
        out.putInt("ic2Water", machine.water());
        out.putString("ic2Machine", machine.id());
        out.putInt("ic2Energy", machine.energy());
        out.putInt("ic2Fuel", machine.fuel());
        if (machine.fuel() > 0) out.putInt("ic2FuelDuration", fuelDuration);
        out.putInt("ic2Progress", machine.progress());
        out.putInt("ic2Delay", connectionDelay);
        if (disabled) out.putBoolean("ic2Disabled", true);
    }

    @Override protected void loadAdditional(ValueInput in) {
        if (nativeTransferPending()) return;
        super.loadAdditional(in);
        EnergyNetwork.loadLoss(in, outputLoss);
        // Empty tags occur on a newly placed block. Reject incomplete existing records.
        boolean saved = in.getString("ic2Machine").isPresent();
        int fallback = saved ? -1 : 0;
        disabled = in.getBooleanOr("ic2Disabled", false);
        try {
            int delay = in.getIntOr("ic2Delay", 2);
            if (delay < 0 || delay > 2 || !machine.id().equals(in.getStringOr("ic2Machine", machine.id())))
                throw new IllegalArgumentException("Invalid machine identity or connection delay");
            // Version zero stores the same first three slots and no tanks or upgrades.
            int version = in.getIntOr("ic2Version", 0);
            if (version < 0 || version > 1) throw new IllegalArgumentException("Unsupported IC2 data version");
            storageMode = machine.id().equals("batbox") ? in.getIntOr("ic2StorageMode", 0) : 0;
            if (storageMode < 0 || storageMode > 6) throw new IllegalArgumentException("Invalid BatBox mode");
            machine.configure(this);
            if (machine.isFurnace()) machine.restoreExperience(in.getDoubleOr("ic2Xp",in.getDoubleOr("xp",0)));
            machine.restoreExtras(in.getIntOr("ic2Mode", 0), in.getIntOr("ic2Heat", 0), in.getIntOr("ic2Water", 0));
            if (machine.canner() != null) machine.canner().restore(
                    in.getStringOr("ic2InputFluid",""), in.getIntOr("ic2InputAmount",0),
                    in.getStringOr("ic2OutputFluid",""), in.getIntOr("ic2OutputAmount",0));
            machine.restore(in.getIntOr("ic2Energy", fallback), in.getIntOr("ic2Fuel", fallback),
                    in.getIntOr("ic2Progress", fallback));
            fuelDuration = Math.clamp(in.getIntOr("ic2FuelDuration", machine.fuel()), machine.fuel(), 16_000);
            connectionDelay = delay;
        } catch (IllegalArgumentException e) {
            disabled = true;
            System.getLogger("ic2").log(System.Logger.Level.WARNING,
                    "Disabled IC2 block at " + getBlockPos() + " (" + e.getMessage() + ")");
        }
    }

    static void tick(Level level, BlockPos pos, BlockState state, MachineEntity entity) {
        if (entity.nativeTransferPending()) return;
        if (entity.disabled || entity.getLootTable() != null) return;
        Machine m = entity.machine;
        int energy = m.energy(), fuel = m.fuel(), progress = m.progress();
        int heat = m.heat(), water = m.water();
        entity.storagePowered = EnergyNetwork.signal(level, pos);
        m.redstone((m.id().equals("centrifuge") || m.id().equals("blast_furnace"))
                ? EnergyNetwork.signal(level, pos, entity, 7, MachineLayout.SIZE) : entity.storagePowered);
        int demand = m.requestedHeat(entity);
        if (demand > 0) for (Direction side : Direction.values()) {
            BlockPos other = pos.relative(side);
            if (level.isLoaded(other) && level.getBlockEntity(other) instanceof HeatSource source) {
                int supplied = Math.clamp(source.drawHeat(Side.valueOf(side.getOpposite().name()),demand), 0, demand);
                m.addHeat(supplied);
                demand -= supplied;
                if (demand == 0) break;
            }
        }
        m.tick(entity);
        if (fuel == 0 && m.fuel() > 0) entity.fuelDuration = m.fuel() + 1;
        entity.lastHeatDrawn = entity.heatDrawn;
        entity.heatDrawn = 0;
        if (!m.id().equals("electric_heat_generator"))
            for (int index = 7; index < MachineLayout.SIZE; index++) {
                ic2.port.transport.Upgrades.operate(level, pos, entity, index);
                if (m.canner() != null || m.id().equals("ore_washing_plant") || m.id().equals("blast_furnace"))
                    MachineContainers.fluidUpgrade(level,pos,entity,entity.getItem(index));
            }
        boolean running = switch (m.id()) {
            case "generator", "iron_furnace" -> m.fuel() > 0;
            case "batbox" -> PowerUnit.redstoneOutput(entity.storageMode, m.energy(), m.capacity(), 32);
            case "blast_furnace", "centrifuge" -> m.operating();
            default -> m.energy() < energy;
        };
        ic2.port.audio.AudioContent.process(level, pos, state, m.id(), progress, m.progress(), running);
        if (state.getValue(LIT) != running) level.setBlock(pos, state.setValue(LIT, running),
                m.id().equals("batbox") ? Block.UPDATE_ALL : Block.UPDATE_CLIENTS);
        boolean connecting = entity.connectionDelay > 0;
        if (connecting) entity.connectionDelay--;
        else EnergyNetwork.enqueue(level, pos, entity);
        if (connecting || heat != m.heat() || water != m.water() || energy != m.energy() || fuel != m.fuel() || progress != m.progress()) entity.setChanged();
    }

    private static String key(ItemStack stack) {
        if (stack.isEmpty()) return "minecraft:air";
        // Never replace named, enchanted or otherwise customized items with plain stacks.
        if (!stack.getComponentsPatch().isEmpty() || stack.getCount() > stack.getMaxStackSize()) return "";
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private static int canFuel(Machine machine, int slot, ItemStack stack) {
        if (slot==0 && machine.id().equals("generator") || slot==2 && machine.id().equals("iron_furnace"))
            return MachineContainers.filledCanTime(stack);
        return 0;
    }
    @Override public int burnTime(int slot) {
        int can=canFuel(machine,slot,getItem(slot));
        return can>0 ? can : MachineContainers.super.burnTime(slot);
    }
    private static String ingredient(Machine machine, int slot, ItemStack stack) {
        if (canFuel(machine,slot,stack)>0) return "ic2:filled_fuel_can";
        // Only a consumed input can carry these components. Never merge tagged output into plain stacks.
        if (slot == 0 && !stack.isEmpty() && stack.getCount() <= stack.getMaxStackSize()
                && (machine.id().equals("macerator") || machine.id().equals("recycler"))) {
            String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            if (id.startsWith("ic2:") && stack.getComponentsPatch().forget(type ->
                    type == DataComponents.CUSTOM_DATA || type == DataComponents.CUSTOM_MODEL_DATA
                    || type == DataComponents.BLOCK_STATE
                    || (machine.id().equals("recycler") && type == DataComponents.ATTRIBUTE_MODIFIERS
                        && ic2.port.equipment.ToolAttack.hasStandardWeaponStats(stack))).isEmpty()) {
                if (machine.id().equals("recycler") || id.equals("ic2:energy_crystal")) return id;
                if (id.equals("ic2:industrial_diamond")) return "minecraft:diamond";
            }
        }
        // Direction, filters and item matching options live in the upgrade stack's components.
        if (slot >= 7 && !stack.isEmpty() && stack.getCount() <= stack.getMaxStackSize()) {
            String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            switch (id) {
                case "ic2:pulling_upgrade", "ic2:ejector_upgrade",
                        "ic2:advanced_pulling_upgrade", "ic2:advanced_ejector_upgrade",
                        "ic2:fluid_pulling_upgrade", "ic2:fluid_ejector_upgrade" -> { return id; }
            }
        }
        if (machine.canner() != null && slot == 2 && stack.getCount() == 1) {
            String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            if (MachineCanner.PORTABLES.containsKey(id)) return id;
        }
        String id = key(stack);
        // Recycling filters match the actual item id, even for third-party dusts with shared tags.
        if (slot == 0 && machine.id().equals("recycler")) return id;
        if (machine.canner() != null && slot == 0 && !id.isEmpty() &&
                stack.typeHolder().tags().map(net.minecraft.tags.TagKey::location)
                        .anyMatch(t -> t.getNamespace().equals("c") && t.getPath().equals("dusts/lapis")))
            return "ic2:lapis_dust";
        return slot == 0 && !id.isEmpty() ? ic2.port.materials.MaterialContent.recipeKey(stack,id) : id;
    }

    @Override public String item(int slot) { return ingredient(machine,slot,getItem(slot)); }
    @Override public int getContainerSize() { return MachineLayout.SIZE; }

    static boolean waterContainer(ItemStack stack) {
        String item = key(stack);
        return item.equals("ic2:water_cell") || item.equals("minecraft:water_bucket");
    }

    private static final Identifier PUMP = Identifier.fromNamespaceAndPath("ic2","pump");

    @Override public boolean pumpWater(boolean simulate) {
        if (level == null || level.isClientSide() || !machine.id().equals("compressor")) return false;
        // Restrict the transaction to loaded IC2 pump tanks. No other FluidPort is a valid source.
        if (!simulate && !pumpWater(true)) return false;
        int needed = 1000;
        for (Direction side : Direction.values()) {
            BlockPos source = worldPosition.relative(side);
            if (!level.isLoaded(source) || !(level.getBlockEntity(source) instanceof FluidPort tank)
                    || !PUMP.equals(BuiltInRegistries.BLOCK.getKey(level.getBlockState(source).getBlock()))) continue;
            needed -= (int)tank.drain("minecraft:water",needed,simulate);
            if (needed == 0) return true;
        }
        return false;
    }

    @Override public int getMaxStackSize(ItemStack stack) {
        if (machine.id().equals("block_cutter") && Machine.bladeStrength(key(stack)) != 0) return 1;
        if (machine.id().equals("compressor") && waterContainer(stack)) return 1;
        return super.getMaxStackSize(stack);
    }

    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        return !disabled && accepts(machine, machine.tier(), slot, stack, this);
    }

    // The client uses these same filters for its predicted slot operations.
    static boolean accepts(Machine machine, int tier, int slot, ItemStack stack, Container inventory) {
        if (slot < 0 || slot >= MachineLayout.SIZE || stack.isEmpty()) return false;
        if (slot==2 && machine.id().equals("blast_furnace")) return FluidSlots.accepts(stack,false,"ic2:air");
        if (slot==2 && machine.id().equals("ore_washing_plant")) return FluidSlots.accepts(stack,false,"minecraft:water");
        if (machine.canner() != null && (slot == 0 || slot == 2)) {
            if (slot==2 && machine.mode()!=MachineCanner.SOLID) {
                return switch (machine.mode()) {
                    case MachineCanner.EMPTY -> FluidSlots.accepts(stack,false,"");
                    case MachineCanner.FILL -> FluidSlots.accepts(stack,true,"");
                    case MachineCanner.ENRICH -> FluidSlots.accepts(stack,false,"") || FluidSlots.accepts(stack,true,"");
                    default -> false;
                };
            }
            String id = ingredient(machine,slot,stack);
            if (!machine.accepts(slot,id)) return false;
            if (slot == 2 && MachineCanner.PORTABLES.containsKey(id))
                return MachineCanner.acceptsPortable(machine.mode(),id,MachineContainers.portableAmount(id,stack));
            if (machine.mode() != MachineCanner.SOLID) return true;
            var other = inventory.getItem(2-slot);
            if (other.isEmpty()) return true;
            String partner = ingredient(machine,2-slot,other);
            return ic2.port.logic.Recipes.find("canner",0,slot==0?id:partner,slot==0?partner:id) != null;
        }
        boolean battery = switch (machine.id()) {
            case "generator" -> slot == 1;
            case "batbox" -> slot == 0 || slot == 1;
            case "iron_furnace", "blast_furnace" -> false;
            default -> slot == 3;
        };
        if (!battery && canFuel(machine,slot,stack)>0) return true;
        if (!battery) return machine.accepts(slot, ingredient(machine,slot,stack));
        boolean discharge = !machine.id().equals("generator") && !(machine.id().equals("batbox") && slot == 0);
        return EnergizedItem.accepts(stack, tier, discharge);
    }

    @Override public int[] getSlotsForFace(Direction face) {
        if (disabled) return new int[0];
        if (machine.id().equals("batbox"))
            return face == Direction.DOWN ? new int[]{0, 1} : new int[]{face == Direction.UP ? 0 : 1};
        if (machine.id().equals("generator")) return new int[]{1, 0};
        // The original InvSlots expose both directions on every face. Only process
        // slots participate: no upgrade, discharge, or internal working slots.
        int[] input = machine.inputSlots(), output = machine.outputSlots();
        int[] result = java.util.Arrays.copyOf(input, input.length + output.length
                + (machine.id().equals("compressor") ? 1 : 0));
        System.arraycopy(output, 0, result, input.length, output.length);
        if (machine.id().equals("compressor")) result[result.length - 1] = 6;
        return result;
    }

    private boolean emptyFuelContainer() {
        int slot = switch (machine.id()) {
            case "generator" -> 0;
            case "iron_furnace" -> 2;
            default -> -1;
        };
        return slot >= 0 && switch (item(slot)) {
            case "ic2:empty_fuel_can" -> true;
            case "ic2:fluid_cell", "minecraft:bucket" -> slot == 2;
            default -> false;
        };
    }

    private boolean emptyCompressorContainer() {
        String item = item(0);
        return item.equals("ic2:fluid_cell") || item.equals("minecraft:bucket");
    }

    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack item, Direction face) {
        if (!canPlaceItem(slot, item)) return false;
        if (machine.id().equals("batbox")) return face != Direction.DOWN && slot == (face == Direction.UP ? 0 : 1);
        if (machine.id().equals("generator")) return slot == 0 || slot == 1;
        for (int input : machine.inputSlots()) {
            if (slot != input) continue;
            // A log, for example, may be smeltable as well as combustible.
            if (machine.id().equals("iron_furnace")) {
                if (slot == 0 && face.getAxis().isHorizontal() && canPlaceItem(2, item)) return false;
                if (slot == 2 && face == Direction.UP && canPlaceItem(0, item)) return false;
            }
            return true;
        }
        return false;
    }

    @Override public boolean canTakeItemThroughFace(int slot, ItemStack item, Direction face) {
        if (disabled) return false;
        if (machine.id().equals("batbox"))
            return face == Direction.DOWN && (slot == 0 || slot == 1) && EnergizedItem.complete(item, machine.tier(), slot == 1);
        boolean horizontal = face.getAxis().isHorizontal();
        if (machine.id().equals("generator")) {
            if (slot == 1) return !horizontal || !emptyFuelContainer();
            return slot == 0 && emptyFuelContainer() && (face != Direction.UP || getItem(1).isEmpty());
        }
        // TileEntityInventory.canExtractItem: another nonempty group on its preferred
        // face takes precedence. A face with no such group falls back to other outputs.
        boolean fuel = emptyFuelContainer(), compressor = emptyCompressorContainer();
        boolean residue = fuel && slot == 2 || compressor && slot == 0;
        boolean product = machine.id().equals("compressor") && slot == 6;
        for (int output : machine.outputSlots()) {
            if (slot == output) product = true;
            if (residue && face == Direction.DOWN && !getItem(output).isEmpty()) return false;
        }
        if (residue && face == Direction.DOWN && compressor && !getItem(6).isEmpty()) return false;
        return residue || product && !(horizontal && fuel || face == Direction.UP && compressor);
    }

    public void cycleMode() {
        if (disabled) return;
        machine.cycleMode();
        setChanged();
    }

    boolean cannerEvent(int event) {
        if (disabled || nativeTransferPending() || !machine.cannerEvent(event)) return false;
        setChanged();
        return true;
    }

    boolean collectExperience(ServerPlayer player) {
        if (disabled || level != player.level() || player.isSpectator() || !stillValid(player)) return false;
        int amount = machine.collectExperience();
        if (amount == 0) return false;
        setChanged();
        net.minecraft.world.entity.ExperienceOrb.award(player.level(),player.position().add(0,.5,.5),amount);
        return true;
    }

    @Override public int storedEu() { return !disabled && machine.id().equals("batbox") ? machine.energy() : 0; }
    @Override public void useEu(int amount) {
        if (amount < 0 || amount > storedEu()) throw new IllegalArgumentException();
        machine.extractEu(amount);
        setChanged();
    }

    @Override public int maxHeat(Side side) {
        if (disabled || !machine.id().equals("electric_heat_generator")
                || side!=Side.valueOf(getBlockState().getValue(((MachineBlock)getBlockState().getBlock()).facing()).name())) return 0;
        return machine.coilCapacity(this);
    }
    @Override public int drawHeat(Side side,int amount) {
        return drawHeat(Math.min(maxHeat(side),amount));
    }
    @Override public int drawHeat(int amount) {
        int supplied = disabled ? 0 : machine.drawHeat(amount);
        if (supplied != 0) {
            heatDrawn += supplied;
            setChanged();
        }
        return supplied;
    }

    @Override public boolean hasFluidPort() { return machine.canner() != null || machine.water() > 0 || machine.fillTank(1, true) > 0; }
    @Override public long fill(String id, long amount, boolean simulate) {
        if (isRemoved() || nativeTransferPending()) return 0;
        if (disabled || amount <= 0) return 0;
        if (machine.canner() != null) {
            long moved = machine.canner().fill(id,amount,simulate);
            if (moved > 0 && !simulate) setChanged();
            return moved;
        }
        String accepted = machine.id().equals("blast_furnace") ? "ic2:air" : "minecraft:water";
        if (!accepted.equals(id)) return 0;
        int filled = machine.fillTank((int)Math.min(8000, amount), simulate);
        if (!simulate && filled > 0) setChanged();
        return filled;
    }

    @Override public long drain(String id, long amount, boolean simulate) {
        if (isRemoved() || nativeTransferPending()) return 0;
        if (disabled || machine.canner() == null || amount <= 0) return 0;
        long moved = machine.canner().drain(id,amount,simulate);
        if (moved > 0 && !simulate) setChanged();
        return moved;
    }
    @Override public String fluidId() { return disabled || machine.canner() == null ? "" : machine.canner().fluidId(); }
    private String layoutName() {
        if (machine.id().equals("compressor") && !getItem(6).isEmpty()) return MachineLayout.COMPRESSOR_RECOVERY;
        return machine.id().equals("blast_furnace") && (!getItem(9).isEmpty() || !getItem(10).isEmpty())
                ? MachineLayout.BLAST_RECOVERY : machine.id();
    }

    @Override public String getExtraData(ServerPlayer player) { return layoutName(); }
    @Override public StreamCodec<? super RegistryFriendlyByteBuf,String> getExtraDataCodec() {
        return ByteBufCodecs.STRING_UTF8;
    }

    private boolean bladeTooWeak() {
        if (!machine.id().equals("block_cutter")) return false;
        int strength = Machine.bladeStrength(item(2));
        return strength == 0 || machine.cuttingRequirement(this) > strength;
    }

    @Override protected AbstractContainerMenu createMenu(int id, Inventory player) {
        return new MachineMenu(id, player, layoutName(), this, new ContainerData() {
            @Override public int get(int index) {
                int value = switch (index / 2) {
                    case 0 -> machine.energy();
                    case 1 -> machine.capacity();
                    case 2 -> machine.progress();
                    case 3 -> machine.duration();
                    case 4 -> machine.fuel();
                    case 5 -> machine.id().equals("batbox") ? storageMode : machine.mode();
                    case 6 -> machine.heat();
                    case 7 -> machine.water();
                    case 8 -> machine.tier();
                    case 9 -> fuelDuration;
                    case 10 -> lastHeatDrawn;
                    case 11 -> disabled ? 1 : 0;
                    case 12 -> bladeTooWeak() ? 1 : 0;
                    case MachineMenu.INPUT_ID -> machine.canner() == null ? 0 : TankItem.code(machine.canner().inputId());
                    case MachineMenu.INPUT_VOLUME -> machine.canner() == null ? 0 : machine.canner().inputAmount();
                    case MachineMenu.OUTPUT_ID -> machine.canner() == null ? 0 : TankItem.code(machine.canner().fluidId());
                    case MachineMenu.OUTPUT_VOLUME -> machine.canner() == null ? 0 : machine.canner().outputAmount();
                    case MachineMenu.XP -> (int)machine.experience();
                    case MachineMenu.WORK_HEAT -> machine.workHeat();
                    case MachineMenu.CUTTING -> machine.cuttingRequirement(MachineEntity.this);
                    default -> throw new IndexOutOfBoundsException(index);
                };
                return (value >>> (16 * (index % 2))) & 65535;
            }
            @Override public void set(int index, int value) {}
            @Override public int getCount() { return MachineMenu.FIELDS * 2; }
        });
    }
}
