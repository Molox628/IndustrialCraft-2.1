package ic2.port.reactor;

import ic2.port.transport.NativeTank;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import static ic2.port.reactor.ReactorContent.*;

/**
 * Identity anchor for a chamber or access hatch. No inventory is saved here.
 * A container exposed to a hopper must never be dropped as the contents of this block.
 */
public final class ReactorAccessEntity extends BlockEntity implements NativeTank.Owner {
    private final boolean chamberAccess;
    private BlockPos cachedCore;

    ReactorAccessEntity(BlockPos pos, BlockState state) {
        super(accessType.get(),pos,state);
        chamberAccess = state.is(chamber.get());
    }

    static boolean current(BlockEntity tile) {
        if (tile.isRemoved() || !(tile.getLevel() instanceof ServerLevel server)
                || !server.getServer().isSameThread()) return false;
        var pos = tile.getBlockPos();
        var chunk = server.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        return chunk != null && chunk.getBlockEntity(pos,LevelChunk.EntityCreationType.CHECK) == tile;
    }

    /** Loaded neighbours only. No reference from this block owns a neighbouring chunk. */
    private ReactorEntity core() {
        if (!current(this)) return null;
        if (chamberAccess) {
            var core = ReactorEntity.attached(level,worldPosition);
            return core != null && core.inventoryReady() ? core : null;
        }
        if (cachedCore != null && level.hasChunkAt(cachedCore)
                && level.getBlockEntity(cachedCore) instanceof ReactorEntity core && core.coolantReady())
            return core;
        var core = ReactorEntity.enclosed(level,worldPosition);
        cachedCore = core == null ? null : core.getBlockPos();
        return core;
    }

    @Override public NativeTank nativeTank() {
        var core = chamberAccess ? core() : null;
        return core != null && core.coolantReady() ? core.nativeTank() : null;
    }

    @Override public NativeTank secondaryTank() {
        var core = chamberAccess ? core() : null;
        return core != null && core.coolantReady() ? core.secondaryTank() : null;
    }

    /** Each lookup fixes the core, its width, and the access block until a structural change. */
    public WorldlyContainer inventory() {
        var core = core();
        return core == null ? null : new Access(core);
    }

    private final class Access implements WorldlyContainer {
        private final ReactorEntity owner;
        private final int revision;
        private final int shape;

        Access(ReactorEntity owner) {
            this.owner = owner;
            revision = owner.accessRevision();
            shape = owner.currentShape();
        }

        private boolean available() {
            return current(ReactorAccessEntity.this) && owner.accessRevision() == revision
                    && (chamberAccess ? owner.inventoryReady() : owner.coolantReady());
        }

        private int physical(int slot) {
            return available() ? ReactorLayout.physical(shape,slot) : -1;
        }

        @Override public int getContainerSize() { return available() ? ReactorLayout.exposedSize(shape) : 0; }
        @Override public int[] getSlotsForFace(Direction side) {
            return java.util.stream.IntStream.range(0,getContainerSize()).toArray();
        }
        @Override public boolean isEmpty() {
            if (!available()) return true;
            for (int i=0; i<ReactorLayout.exposedSize(shape); i++)
                if (!owner.getItem(ReactorLayout.physical(shape,i)).isEmpty()) return false;
            return true;
        }
        @Override public ItemStack getItem(int slot) {
            int index = physical(slot);
            return index < 0 ? ItemStack.EMPTY : owner.getItem(index);
        }
        @Override public ItemStack removeItem(int slot, int count) {
            int index = physical(slot);
            return index < 0 || count <= 0 ? ItemStack.EMPTY : owner.removeItem(index,count);
        }
        @Override public ItemStack removeItemNoUpdate(int slot) {
            int index = physical(slot);
            return index < 0 ? ItemStack.EMPTY : owner.removeItemNoUpdate(index);
        }
        @Override public void setItem(int slot, ItemStack stack) {
            int index = physical(slot);
            // Vanilla restores a failed extraction through setItem, including output-only slots.
            if (index >= 0) owner.setItem(index,stack);
        }
        @Override public int getMaxStackSize(ItemStack stack) { return owner.getMaxStackSize(stack); }
        @Override public void setChanged() { if (available()) owner.setChanged(); }
        @Override public boolean stillValid(Player player) {
            return available() && Container.stillValidBlockEntity(ReactorAccessEntity.this,player);
        }
        @Override public void clearContent() {
            if (!available()) return;
            for (int i=0; i<ReactorLayout.exposedSize(shape); i++)
                owner.removeItemNoUpdate(ReactorLayout.physical(shape,i));
            owner.setChanged();
        }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) {
            int index = physical(slot);
            return index >= 0 && owner.canPlaceItem(index,stack);
        }
        @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
            int index = physical(slot);
            return index >= 0 && owner.canPlaceItemThroughFace(index,stack,side);
        }
        @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
            int index = physical(slot);
            return index >= 0 && owner.canTakeItemThroughFace(index,stack,side);
        }
    }
}
