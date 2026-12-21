package ic2.port.energy;

import ic2.port.EnergyNetwork;
import ic2.port.materials.ConstructionWall;
import ic2.port.materials.Obscuration;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

public final class WireEntity extends BlockEntity {
    private int sampledTicks, signal;
    private boolean refresh = true;
    // The casing belongs to the tile, not the connection state. Adding foam, colour and
    // obscuration to every cable variant would multiply thousands of states.
    private static final int NONE = 0, SOFT = 1, HARD = 2;
    private int foam, surface;
    private DyeColor foamColor = DyeColor.WHITE;
    private static final Identifier WALL = Identifier.parse("ic2:wall");
    private static final Identifier WET_FOAM = Identifier.parse("ic2:foam");

    WireEntity(BlockPos pos, BlockState state) { super(EnergyContent.wireType.get(), pos, state); }

    public Cable cable() {
        BlockState state = getBlockState();
        return ((WireBlock)state.getBlock()).cable(state);
    }

    /** An add-on can close or recolour a port without causing a neighbouring block update. */
    public void syncPort(ServerLevel world, Direction side, boolean connected) {
        if (isRemoved() || world != level || !world.isLoaded(worldPosition)) return;
        var property = WireBlock.PROPERTY_BY_DIRECTION.get(side);
        var state = getBlockState();
        if (state.getValue(property) != connected)
            world.setBlock(worldPosition, state.setValue(property, connected), Block.UPDATE_CLIENTS);
    }

    private final Obscuration skins = new Obscuration();
    public Obscuration skins() { return skins; }

    public boolean print(Direction side, Obscuration.Sample sample) {
        if (!hardened() || isRemoved() || level == null || level.isClientSide() || !skins.apply(side, sample)) return false;
        updateCasing();
        return true;
    }

    public boolean isFoamed() { return foam != NONE; }
    public boolean hardened() { return foam == HARD; }
    public boolean foam() { return foam == NONE && changeFoam(SOFT); }
    boolean harden() { return foam == SOFT && changeFoam(HARD); }
    boolean stripFoam() { return isFoamed() && changeFoam(NONE); }
    DyeColor foamColor() { return foamColor; }
    int surface() { return surface; }

    BlockState casing() {
        return BuiltInRegistries.BLOCK.getValue(hardened() ? WALL : WET_FOAM).defaultBlockState();
    }

    private boolean changeFoam(int next) {
        if (level == null || level.isClientSide() || isRemoved()) return false;
        foam = next;
        foamColor = next == HARD ? DyeColor.LIGHT_GRAY : DyeColor.WHITE;
        surface = 0;
        skins.clear();
        updateCasing();
        return true;
    }

    boolean paintFoam(DyeColor dye) {
        if (!hardened() || isRemoved() || level == null || foamColor == dye && surface == 0) return false;
        if (!level.isClientSide()) {
            foamColor = dye;
            surface = 0;
            skins.clear();
            updateCasing();
        }
        return true;
    }

    public boolean applySurface(int sample) {
        if (!hardened() || isRemoved() || level == null || sample <= 0 || sample > ConstructionWall.SAMPLES.size() || sample == surface) return false;
        if (!level.isClientSide()) {
            surface = sample;
            skins.clear();
            updateCasing();
        }
        return true;
    }

    void copyFoam(WireEntity old) {
        if (!old.isFoamed()) return;
        foam = old.foam;
        foamColor = old.foamColor;
        surface = old.surface;
        skins.copy(old.skins);
        updateCasing();
    }

    private void updateCasing() {
        setChanged();
        BlockState state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        level.updateNeighborsAt(worldPosition, state.getBlock());
    }

    private void cure(Level world, BlockPos pos) {
        int light = world.getMaxLocalRawBrightness(pos);
        for (Direction side : Direction.values()) {
            if (light >= 15) break;
            BlockPos other = pos.relative(side);
            if (world.isLoaded(other)) light = Math.max(light, world.getMaxLocalRawBrightness(other));
        }
        if (world.getRandom().nextFloat() < 1f / (300 * 20 * (16 - light))) harden();
    }

    void tick(Level level, BlockPos pos, BlockState state) {
        if (foam == SOFT) cure(level, pos);
        Cable cable = cable();
        if (refresh) {
            refresh = false;
            BlockState next = WireBlock.connections(level, pos, state, cable);
            if (next != state && level.setBlock(pos, next, Block.UPDATE_ALL)) state = next;
        }
        if (cable.material() == Cable.Material.SPLITTER) {
            boolean connected = !EnergyNetwork.signal(level, pos);
            if (state.getValue(LIT) != connected)
                level.setBlock(pos, state.setValue(LIT, connected), Block.UPDATE_CLIENTS);
            if (!connected) return;
        }
        EnergyNetwork.enqueue(level, pos, this, cable);
    }

    int signal() { return signal; }

    /** Like TileEntityCableDetector, sample the current load once every 32 ticks. */
    public void sample(ServerLevel level, int energy) {
        var state = getBlockState();
        if (((WireBlock)state.getBlock()).cable.material() != Cable.Material.DETECTOR || ++sampledTicks < 32) return;
        sampledTicks = 0;
        boolean active = energy > 0;
        int next = (int)Math.min(15, 15L * energy / Cable.Material.DETECTOR.capacity);
        if (signal != next) {
            signal = next;
            setChanged();
        }
        if (active != state.getValue(LIT)) level.setBlock(getBlockPos(), state.setValue(LIT, active), Block.UPDATE_ALL);
    }

    /** TileEntityCable.onNetworkEvent(0). Only a successfully removed wire can burn. */
    public void melt(ServerLevel world) {
        if (isRemoved() || level != world || !world.isLoaded(worldPosition)
                || world.getBlockEntity(worldPosition) != this || !world.removeBlock(worldPosition, false)) return;
        var random = world.getRandom();
        world.playSound(null, worldPosition, SoundEvents.GENERIC_BURN, SoundSource.BLOCKS,
                .5f, 2.6f + (random.nextFloat() - random.nextFloat()) * .8f);
        for (int i = 0; i < 8; i++)
            world.sendParticles(ParticleTypes.LARGE_SMOKE, worldPosition.getX() + random.nextDouble(),
                    worldPosition.getY() + 1.2, worldPosition.getZ() + random.nextDouble(), 1, 0, 0, 0, 0);
    }

    public void strip(ServerLevel level) {
        var state = getBlockState();
        var block = (WireBlock)state.getBlock();
        if (block.cable.insulation() > 0)
            block.replace(level, getBlockPos(), state, block.cable.insulation() - 1);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("ic2Foam", foam);
        if (hardened()) {
            tag.putInt("ic2FoamColor", foamColor.ordinal());
            tag.putInt("ic2Surface", surface);
            skins.sync(tag);
        }
        return tag;
    }
    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        if (isFoamed()) out.putInt("ic2Foam", foam);
        if (hardened()) {
            out.putInt("ic2FoamColor", foamColor.ordinal());
            if (surface > 0) out.putInt("ic2Surface", surface);
            skins.save(out);
        }
        if (signal > 0) out.putInt("ic2Signal", signal);
    }
    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        foam = Math.clamp(in.getIntOr("ic2Foam", NONE), NONE, HARD);
        int color = hardened() ? in.getIntOr("ic2FoamColor", 0) : 0;
        foamColor = color >= 0 && color < DyeColor.VALUES.size() ? DyeColor.VALUES.get(color) : DyeColor.WHITE;
        int sample = hardened() ? in.getIntOr("ic2Surface", 0) : 0;
        surface = sample >= 0 && sample <= ConstructionWall.SAMPLES.size() ? sample : 0;
        if (hardened()) skins.load(in); else skins.clear();
        signal = Math.clamp(in.getIntOr("ic2Signal", 0), 0, 15);
    }
}
