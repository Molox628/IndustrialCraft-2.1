package ic2.port.reactor;

import ic2.api.transport.FluidPort;
import ic2.port.MachineContainers;
import ic2.port.devices.DeviceLayout;
import ic2.port.devices.DeviceMenu;
import ic2.port.transport.NativeTank;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.state.BlockState;
import static ic2.port.reactor.ReactorContent.*;

public final class ReactorPortEntity extends ReactorInventory implements FluidPort, NativeTank.Owner, DeviceMenu.Source {
    private BlockPos cachedCore;

    @Override public NativeTank nativeTank() {
        var reactor = owner();
        return reactor == null ? null : reactor.nativeTank();
    }
    @Override public NativeTank secondaryTank() {
        var reactor = owner();
        return reactor == null ? null : reactor.secondaryTank();
    }

    ReactorPortEntity(BlockPos pos, BlockState state) {
        // Worlds before 26.4.10 have no Items list. The slot starts empty in those saves.
        super(portType.get(), pos, state, 1, null);
    }

    @Override public String panel() { return DeviceLayout.REACTOR_PORT; }
    @Override public int field(DeviceLayout.Field field) { return 0; }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory player) {
        return new DeviceMenu(id,player,this);
    }
    @Override Component status() {
        var reactor = owner();
        return reactor == null ? getDefaultName() : reactor.status();
    }

    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        return DeviceMenu.accepts(panel(),slot,stack,0,"");
    }

    // InvSlotUpgrade is Access.NONE in Experimental. Only players can install or remove it.
    @Override public int[] getSlotsForFace(Direction face) { return new int[0]; }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack item, Direction side) { return false; }

    @Override void serverTick() {
        var upgrade = getItem(0);
        if (upgrade.isEmpty() || !canPlaceItem(0,upgrade)) return;
        var reactor = owner();
        if (reactor == null || reactor.nativeTransferPending()) return;
        MachineContainers.fluidUpgrade(level,worldPosition,this,upgrade);
    }

    private ReactorEntity owner() {
        if (level == null || level.isClientSide() || isRemoved()) return null;
        if (cachedCore != null && level.hasChunkAt(cachedCore)
                && level.getBlockEntity(cachedCore) instanceof ReactorEntity reactor
                && reactor.coolantReady()) return reactor;
        var reactor = ReactorEntity.enclosed(level, worldPosition);
        cachedCore = reactor == null ? null : reactor.getBlockPos();
        return reactor;
    }

    @Override public long fill(String fluid, long amount, boolean simulate) {
        var reactor = owner();
        if (reactor == null || reactor.nativeTransferPending()) return 0;
        int result = reactor.portTanks().fill(fluid, amount, simulate);
        if (result != 0 && !simulate) reactor.setChanged();
        return result;
    }

    @Override public long drain(String fluid, long amount, boolean simulate) {
        var reactor = owner();
        if (reactor == null || reactor.nativeTransferPending()) return 0;
        int result = reactor.portTanks().drain(fluid, amount, simulate);
        if (result != 0 && !simulate) reactor.setChanged();
        return result;
    }

    @Override public String fluidId() {
        var reactor = owner();
        return reactor == null ? "" : reactor.portTanks().fluidId();
    }

    InteractionResult useCell(ItemStack held, Player player, InteractionHand hand) {
        // Cells use WorldCells with exact amounts. This block fallback handles only whole buckets.
        if (!ReactorEntity.containerId(held).endsWith("bucket")) return InteractionResult.TRY_WITH_EMPTY_HAND;
        String fluid=ReactorEntity.coldFluid(held);
        boolean cold=!fluid.isEmpty();
        if (!cold && !held.is(net.minecraft.world.item.Items.BUCKET)) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        var reactor = owner();
        if (reactor == null || reactor.nativeTransferPending()) return InteractionResult.PASS;
        var tanks = reactor.portTanks();
        String available=tanks.fluidId();
        var replacement=ReactorEntity.replacement(held,available);
        if (!replacement.isEmpty() && (cold ? tanks.fill(fluid,1000,true)==1000 : tanks.drain(available,1000,true)==1000)) {
            if (cold) tanks.fill(fluid,1000,false);
            else tanks.drain(available,1000,false);
            reactor.setChanged();
            held.shrink(1);
            if (held.isEmpty()) player.setItemInHand(hand, replacement);
            else player.getInventory().placeItemBackInInventory(replacement, net.minecraft.util.Prediction.SERVER_ONLY);
        }
        player.sendOverlayMessage(reactor.status());
        return InteractionResult.SUCCESS;
    }
}
