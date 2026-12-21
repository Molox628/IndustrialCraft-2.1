package ic2.port.energy;

import ic2.api.energy.EnergyLoss;
import ic2.api.energy.Side;
import ic2.api.energy.TeleporterStorage;
import ic2.port.EnergyNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

final class PowerEntity extends DispenserBlockEntity implements WorldlyContainer, TeleporterStorage, EnergyLoss.Owner {
    private final EnergyLoss outputLoss = new EnergyLoss();
    @Override public EnergyLoss outputLoss() { return outputLoss; }

    final PowerUnit unit;
    private boolean disabled;
    private int delay = 2;

    PowerEntity(BlockPos pos, BlockState state) {
        super(EnergyContent.powerType.get(), pos, state);
        unit = new PowerUnit(((PowerBlock)state.getBlock()).kind, this::setChanged);
        setItems(net.minecraft.core.NonNullList.withSize(getContainerSize(), ItemStack.EMPTY));
    }

    @Override public int storedEu() {
        return disabled || unit.kind.transformer || getLootTable() != null ? 0 : unit.energy();
    }
    @Override public void useEu(int amount) {
        if (amount < 0 || amount > storedEu()) throw new IllegalArgumentException("Invalid teleporter debit");
        unit.extractEu(amount);
    }

    @Override protected Component getDefaultName() { return getBlockState().getBlock().getName(); }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        EnergyNetwork.saveLoss(out, outputLoss);
        out.putString("ic2Unit", unit.kind.name());
        out.putInt("ic2Energy", unit.energy());
        out.putInt("ic2Mode", unit.mode());
        out.putInt("ic2Delay", delay);
        if (disabled) out.putBoolean("ic2Disabled", true);
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        EnergyNetwork.loadLoss(in, outputLoss);
        disabled = in.getBooleanOr("ic2Disabled", false);
        try {
            delay = in.getIntOr("ic2Delay", 2);
            if (!unit.kind.name().equals(in.getStringOr("ic2Unit", unit.kind.name())) || delay < 0 || delay > 2)
                throw new IllegalArgumentException("Wrong power unit or network delay");
            unit.restore(in.getIntOr("ic2Energy", 0), in.getIntOr("ic2Mode", 0));
        } catch (IllegalArgumentException invalid) {
            disabled = true;
            System.getLogger("ic2").log(System.Logger.Level.WARNING, "Disabled power unit at " + getBlockPos(), invalid);
        }
    }

    static void tick(Level level, BlockPos pos, BlockState state, PowerEntity entity) {
        if (entity.disabled || entity.getLootTable() != null) return;
        PowerUnit unit = entity.unit;
        unit.configure(Side.valueOf(state.getValue(FACING).name()), EnergyNetwork.signal(level, pos));
        if (!unit.kind.transformer) {
            int tier = unit.kind.tier;
            int used = EnergizedItem.transfer(entity.getItem(0), tier, unit.energy(), false);
            unit.extractEu(used);
            int received = StorageSlots.discharge(entity.getItem(1), tier, unit.demandedEu());
            unit.insertEu(received);
        }
        boolean lit = unit.stepUp() || unit.redstoneOutput();
        if (state.getValue(LIT) != lit) level.setBlock(pos, state.setValue(LIT, lit), Block.UPDATE_ALL);
        if (entity.delay > 0) {
            entity.delay--;
            entity.setChanged();
        } else {
            EnergyNetwork.enqueue(level, pos, entity, unit);
        }
    }

    @Override public int getContainerSize() { return unit.kind.transformer ? 0 : 2; }

    private boolean enabled() {
        return !disabled && !isRemoved() && getLootTable() == null;
    }
    @Override public boolean stillValid(Player player) { return enabled() && super.stillValid(player); }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        return enabled() && !unit.kind.transformer && StorageSlots.accepts(slot, stack, unit.kind.tier);
    }
    @Override public int[] getSlotsForFace(Direction face) {
        return !enabled() || unit.kind.transformer ? new int[0] : new int[]{0, 1};
    }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
        return enabled() && !unit.kind.transformer && StorageSlots.canInsert(slot, stack, unit.kind.tier, side);
    }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return enabled() && !unit.kind.transformer && StorageSlots.canExtract(this, slot, side);
    }

    private void selectMode(int mode) {
        unit.restore(unit.energy(), mode);
        unit.configure(Side.valueOf(getBlockState().getValue(FACING).name()), EnergyNetwork.signal(level, worldPosition));
        setChanged();
        boolean lit = unit.stepUp() || unit.redstoneOutput();
        if (lit != getBlockState().getValue(LIT))
            level.setBlock(worldPosition, getBlockState().setValue(LIT, lit), Block.UPDATE_ALL);
    }

    @Override protected AbstractContainerMenu createMenu(int id, Inventory player) {
        return StorageMenu.server(id, player, StorageLayout.valueOf(unit.kind.name()), this,
                unit::energy, unit::mode, this::selectMode);
    }
}
