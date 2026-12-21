package ic2.port.rotors;

import dev.architectury.registry.menu.ExtendedMenuDataProvider;
import ic2.api.energy.KineticSource;
import ic2.api.energy.Side;
import ic2.port.config.ExperimentalConfig;
import ic2.port.generation.GeneratorEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import static ic2.port.rotors.Rotor.Flow.*;
import static ic2.port.rotors.Rotor.Status.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

public final class RotorEntity extends BaseContainerBlockEntity
        implements WorldlyContainer, KineticSource, ExtendedMenuDataProvider<Boolean> {
    private final boolean water;
    private NonNullList<ItemStack> contents = NonNullList.withSize(1, ItemStack.EMPTY);
    private Rotor.Output output = Rotor.STOPPED;
    private RotorMotion motion = RotorMotion.EMPTY;
    private Rotor.Status condition = MISSING;
    private Rotor.Flow flow;
    private Direction facing;
    private long lastDraw = Long.MIN_VALUE;
    private int drawn;
    private int windObstructions;

    RotorEntity(BlockPos pos, BlockState state) {
        super(RotorContent.machine.get(), pos, state);
        water = state.getBlock() == RotorContent.water.get();
    }

    static Rotor accepted(ItemStack stack, boolean water) {
        return !stack.isEmpty() && stack.getItem() instanceof RotorContent.RotorItem item
                && (!water || item.rotor.acceptsWater()) ? item.rotor : null;
    }

    @Override protected Component getDefaultName() { return getBlockState().getBlock().getName(); }
    @Override public int getContainerSize() { return 1; }
    @Override public int getMaxStackSize() { return 1; }
    @Override protected NonNullList<ItemStack> getItems() { return contents; }
    @Override protected void setItems(NonNullList<ItemStack> items) { contents = items; }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot == 0 && accepted(stack, water) != null;
    }
    // Both original InvSlotConsumableKineticRotor instances have Access.IO and InvSide.ANY.
    @Override public int[] getSlotsForFace(Direction face) { return new int[]{0}; }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
        return canPlaceItem(slot, stack);
    }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack item, Direction side) { return slot == 0; }

    @Override public Boolean getExtraData(ServerPlayer player) { return water; }
    @Override public StreamCodec<? super RegistryFriendlyByteBuf, Boolean> getExtraDataCodec() {
        return ByteBufCodecs.BOOL;
    }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory player) {
        return new RotorMenu(id, player, water, this);
    }

    private Rotor.Flow biome(BlockPos pos) {
        var biome = level.getBiome(pos.getX(), pos.getY(), pos.getZ());
        return biome.is(BiomeTags.IS_OCEAN) ? OCEAN : biome.is(BiomeTags.IS_RIVER) ? RIVER : null;
    }

    private record Shore(int distance, boolean front) {}
    private Shore nearestShore() {
        for (int distance = 1; distance < 200; distance++) {
            var front = worldPosition.relative(facing, distance);
            if (!level.isLoaded(front) || biome(front) == null) return new Shore(distance, true);
            var rear = worldPosition.relative(facing, -distance);
            if (!level.isLoaded(rear) || biome(rear) == null) return new Shore(distance, false);
        }
        return new Shore(200, true);
    }

    /** Check the rotor plane before counting blocked columns across the wider intake and exhaust. */
    private int occupied(int diameter, boolean plane) {
        int width = diameter / 2 * (plane ? 1 : 2);
        int depth = plane ? 1 : diameter * 3;
        Direction right = facing.getClockWise();
        var pos = new BlockPos.MutableBlockPos();
        // A carbon rotor tests 29,547 blocks. Resolve each touched chunk once, without tickets.
        int xRadius = facing.getStepX() == 0 ? width : depth;
        int zRadius = facing.getStepZ() == 0 ? width : depth;
        int minX = (worldPosition.getX() - xRadius) >> 4, maxX = (worldPosition.getX() + xRadius) >> 4;
        int minZ = (worldPosition.getZ() - zRadius) >> 4, maxZ = (worldPosition.getZ() + zRadius) >> 4;
        var chunks = new LevelChunk[maxX - minX + 1][maxZ - minZ + 1];
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++)
            chunks[x - minX][z - minZ] = level.getChunkSource().getChunkNow(x, z);
        int occupied = 0;
        for (int dy = -width; dy <= width; dy++) for (int dx = -width; dx <= width; dx++) {
            boolean blocked = false;
            for (int dz = plane ? 1 : -depth; dz <= depth; dz++) {
                pos.set(worldPosition.getX() + dz * facing.getStepX() + dx * right.getStepX(), worldPosition.getY() + dy,
                        worldPosition.getZ() + dz * facing.getStepZ() + dx * right.getStepZ());
                var chunk = chunks[(pos.getX() >> 4) - minX][(pos.getZ() >> 4) - minZ];
                if (chunk == null) {
                    if (plane) return -1;
                    blocked = true;
                    continue;
                }
                var state = chunk.getBlockState(pos);
                if (water ? state.getBlock() == Blocks.WATER : state.isAir()) continue;
                if (plane || state.getBlock() == getBlockState().getBlock() && !pos.equals(worldPosition)) return -1;
                blocked = true;
            }
            if (blocked) occupied++;
        }
        return occupied;
    }

    void tick() {
        var stack = getItem(0);
        var rotor = accepted(stack, water);
        var direction = getBlockState().getValue(HORIZONTAL_FACING);
        long now = level.getGameTime();
        boolean sample = Math.floorMod(now + worldPosition.hashCode(), water ? 20 : 32) == 0;
        if (!sample && motion.rotor() == rotor && facing == direction) return;
        facing = direction;
        flow = water ? biome(worldPosition) : WIND;
        // TileEntityWaterKineticGenerator uses its reduced diameter outside ocean biomes.
        int diameter = rotor == null ? 0 : rotor.diameter(flow == null ? RIVER : flow);
        output = Rotor.STOPPED;
        float speed = 0;
        if (flow == null) condition = BIOME;
        else if (rotor == null) condition = MISSING;
        else if (occupied(diameter, true) != 0) condition = BLOCKED;
        else {
            int obstacles = occupied(diameter, false);
            if (!water) windObstructions = obstacles > 0 && obstacles <= (diameter + 1) / 2 ? 0 : obstacles;
            if (obstacles < 0) condition = OVERLAP;
            else {
                float factor = (float) Math.max(0, ExperimentalConfig.number("balance/energy/kineticgenerator/" +
                        (water ? "water" : "wind"), 1));
                if (water) {
                    var shore = nearestShore();
                    output = rotor.water(flow, level.getOverworldClockTime(), shore.distance(), obstacles,
                            flow == RIVER ? level.getRandom().nextFloat() : 0, factor);
                    boolean reverse = flow.reverse(facing.getStepX(), facing.getStepZ(), shore.front());
                    speed = rotor.rotation(flow, output.strength(), reverse);
                    condition = RUNNING;
                } else {
                    output = rotor.wind(GeneratorEntity.windAt(level, worldPosition), obstacles, factor);
                    speed = rotor.rotation(WIND, output.strength(), false);
                    condition = rotor.windStatus(output.strength());
                }
            }
        }
        // Replacing a rotor or reloading the chunk updates its appearance immediately, without extra wear.
        if (sample && output.wear() > 0) {
            int damage = stack.getDamageValue() + output.wear();
            if (damage >= rotor.durability) {
                setItem(0, ItemStack.EMPTY);
                output = Rotor.STOPPED;
                condition = MISSING;
                rotor = null;
            } else stack.setDamageValue(damage);
            setChanged();
        }
        var updated = motion.update(rotor, diameter, speed, now);
        if (updated != motion) {
            motion = updated;
            setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    public Rotor rotor() { return motion.rotor(); }
    public double strength() { return output.strength(); }
    /** Use the last obstruction survey with the current wind, without testing thousands of blocks per click. */
    public record WindReading(Rotor.Status status, int obstructions, int distance, double strength) {}
    public WindReading windReading() {
        var blade = accepted(getItem(0), false);
        if (water || blade == null) return new WindReading(MISSING, 0, 0, 0);
        if (blade != rotor() || condition == MISSING || condition == BLOCKED)
            return new WindReading(BLOCKED, 0, 0, 0);
        if (condition == OVERLAP) return new WindReading(OVERLAP, -1, blade.diameter * 3, 0);
        double wind = GeneratorEntity.windAt(level, worldPosition);
        return new WindReading(condition, windObstructions, 0, blade.wind(wind, windObstructions, 1).strength());
    }
    RotorMotion motion() { return motion; }
    Rotor.Status condition() { return condition; }
    int output() { return output.ku(); }
    boolean river() { return flow == RIVER; }

    @Override public int drawKinetic(Side side, int amount, boolean simulate) {
        if (level == null || level.isClientSide() || side == null || amount <= 0 || facing == null
                || facing != getBlockState().getValue(HORIZONTAL_FACING) || !side.opposite().name().equals(facing.name())
                || rotor() == null || accepted(getItem(0), water) != rotor()) return 0;
        long tick = level.getGameTime();
        int used = tick == lastDraw ? drawn : 0;
        int taken = Math.min(amount, Math.max(0, output.ku() - used));
        if (!simulate && taken > 0) {
            lastDraw = tick;
            drawn = used + taken;
        }
        return taken;
    }

    Component status() {
        var message = Component.literal(output.ku() + " kU/t");
        if (!water) message.append(" · " + (int) output.strength() + " MCW");
        if (condition != RUNNING) message.append(" · ").append(Component.translatable(RotorMenu.message(condition)));
        if (rotor() != null) message.append(" · " + rotor().health(getItem(0).getDamageValue()) + "%");
        return message;
    }

    /** Full chunk stream and subsequent single-block updates share the same compact visual snapshot. */
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putString("rotorView", rotor() == null ? "" : rotor().item());
        if (rotor() != null) {
            tag.putInt("diameter", motion.diameter());
            tag.putFloat("angle", motion.angle());
            tag.putFloat("speed", motion.speed());
            tag.putLong("epoch", motion.tick());
        }
        return tag;
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        ContainerHelper.saveAllItems(out, contents);
        // A watchable chunk can be outside the server simulation radius and receive no tick yet.
        if (rotor() != null && accepted(getItem(0), water) == rotor()) {
            out.putInt("diameter", motion.diameter());
            out.putFloat("angle", motion.angle());
            out.putFloat("speed", motion.speed());
            out.putLong("epoch", motion.tick());
        }
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        var visual = in.getString("rotorView");
        Rotor material = null;
        if (visual.isPresent() && level != null && level.isClientSide()) {
            for (var rotor : Rotor.values()) {
                if (rotor.item().equals(visual.get())) material = rotor;
            }
        } else {
            contents = NonNullList.withSize(1, ItemStack.EMPTY);
            ContainerHelper.loadAllItems(in, contents);
            material = accepted(getItem(0), water);
            facing = null;
        }
        motion = RotorMotion.restore(material, water, in.getIntOr("diameter", 0), in.getLongOr("epoch", 0),
                in.getFloatOr("angle", 0), in.getFloatOr("speed", 0));
    }
}
