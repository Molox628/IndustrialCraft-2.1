package ic2.port.materials;

import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Only printed faces are synchronized. The base paint remains in the wall's block state. */
public final class WallEntity extends BlockEntity {
    public static RegistrySupplier<BlockEntityType<WallEntity>> type;
    private final Obscuration skins = new Obscuration();

    public WallEntity(BlockPos pos, BlockState state) { super(type.get(), pos, state); }
    public Obscuration skins() { return skins; }

    boolean print(Direction side, Obscuration.Sample sample) {
        if (level == null || isRemoved() || level.isClientSide() || !skins.apply(side, sample)) return false;
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        return true;
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        skins.save(out);
    }
    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        skins.load(in);
    }
    @Override public void removeComponentsFromTag(ValueOutput out) {
        super.removeComponentsFromTag(out);
        // Ctrl + pick-block should also yield an ordinary coloured wall.
        out.discard("ic2Faces");
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        skins.sync(tag);
        return tag;
    }
}
