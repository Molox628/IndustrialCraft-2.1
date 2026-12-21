package ic2.port.reactor;

import ic2.api.energy.HeatSource;
import ic2.api.energy.Side;
import ic2.api.transport.FluidPort;
import ic2.port.transport.NativeTank;
import ic2.port.MachineContainers;
import ic2.port.transport.FluidSlots;
import ic2.port.config.ExperimentalConfig;
import ic2.port.devices.DeviceLayout;
import ic2.port.devices.DeviceMenu;
import ic2.port.devices.LiquidExchange;
import ic2.port.logic.MachineCanner;
import ic2.port.transport.Upgrades;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import static ic2.port.reactor.CoolantCircuit.*;
import static ic2.port.reactor.ReactorContent.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;

/** Slots 0..9 hold heat conductors. 10→11 empties hot cells and 12→13 fills cold cells. */
public final class HeatExchangerEntity extends ReactorInventory implements HeatSource, FluidPort, NativeTank.Owner, DeviceMenu.Source {
    private final NativeTank inlet, outlet;
    @Override public NativeTank nativeTank() { return inlet; }
    @Override public NativeTank secondaryTank() { return outlet; }

    private final LiquidExchange tanks = new LiquidExchange();

    HeatExchangerEntity(BlockPos pos, BlockState state) {
        super(exchangerType.get(), pos, state, MenuType.GENERIC_9x2, 2);
        inlet = NativeTank.inlet(this,LiquidExchange.CAPACITY,tanks::inputId,tanks::input,tanks,
                side -> side != null,LiquidExchange.PRODUCTS::containsKey);
        outlet = NativeTank.outlet(this,LiquidExchange.CAPACITY,tanks::output,tanks,side -> side != null);
    }

    static int huPerMb() { return huPerMb(HOT); }
    public static int huPerMb(String fluid) {
        String suffix = LiquidExchange.LAVA.equals(fluid) ? "Lava" : "HotCoolant";
        return Math.max(1, Math.round(20f * (float)ExperimentalConfig.number(
                "balance/energy/fluidconversion/heatExchanger"+suffix, 1)));
    }

    @Override public String panel() { return DeviceLayout.EXCHANGER; }
    @Override public int field(DeviceLayout.Field field) {
        return switch (field) {
            case INPUT -> tanks.input();
            case OUTPUT -> tanks.output();
            case INPUT_FLUID -> MachineCanner.fluidCode(tanks.inputId());
            case OUTPUT_FLUID -> MachineCanner.fluidCode(tanks.fluidId());
            case HEAT -> tanks.previous(level.getGameTime());
            case MAX_HEAT -> capacityPerTick();
            default -> 0;
        };
    }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory player) {
        return new DeviceMenu(id,player,this);
    }
    @Override public boolean canPlaceItem(int slot, ItemStack item) {
        return DeviceMenu.accepts(panel(),slot,item,0,tanks.fluidId());
    }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack item, Direction side) {
        return slot>=0 && slot<14 && canPlaceItem(slot,item);
    }
    @Override public int getMaxStackSize(ItemStack stack) {
        return stack.getItem()==conductor.get() ? 1 : super.getMaxStackSize(stack);
    }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return slot==11 || slot==13;
    }
    @Override public long fill(String fluid, long amount, boolean simulate) {
        if (isRemoved() || nativeTransferPending()) return 0;
        long result=tanks.fill(fluid,amount,simulate);
        if (!simulate && result>0) setChanged();
        return result;
    }
    @Override public long drain(String fluid, long amount, boolean simulate) {
        if (isRemoved() || nativeTransferPending()) return 0;
        long result=tanks.drain(fluid,amount,simulate);
        if (!simulate && result>0) setChanged();
        return result;
    }
    @Override public String fluidId() { return tanks.fluidId(); }

    private void processCell(int slot,boolean empty) {
        var in=getItem(slot);
        if (!canPlaceItem(slot,in)) return;
        String fluid = empty ? FluidSlots.contents(in) : tanks.fluidId();
        int limit = empty ? (int)tanks.fill(fluid,Integer.MAX_VALUE,true) : tanks.output();
        int moved = FluidSlots.exchange(this,slot,slot+1,!empty,fluid,limit);
        if (moved <= 0) return;
        if (empty) tanks.fill(fluid,moved,false);
        else tanks.drain(fluid,moved,false);
    }

    private int capacityPerTick() {
        int count=0;
        for (int slot=0; slot<LiquidExchange.CONDUCTORS; slot++)
            if (getItem(slot).getItem()==conductor.get()) count++;
        return count*LiquidExchange.CONDUCTOR_HU;
    }

    @Override void serverTick() {
        if (nativeTransferPending()) return;
        if (tanks.input()>0 && tanks.exchange(capacityPerTick(),huPerMb(tanks.inputId()))>0) setChanged();
        processCell(10,true);
        processCell(12,false);
        setActive(tanks.heat()>0);
        for (int i=14; i<=16; i++) {
            var upgrade=getItem(i);
            if (upgrade.isEmpty() || !canPlaceItem(i,upgrade)) continue;
            if (Upgrades.isItemModule(upgrade)) Upgrades.operate(level,worldPosition,this,i);
            else MachineContainers.fluidUpgrade(level,worldPosition,this,upgrade);
        }
    }

    @Override public int maxHeat(Side side) {
        return side!=null && side.name().equals(getBlockState().getValue(FACING).name()) ? capacityPerTick() : 0;
    }
    @Override public int drawHeat(Side side,int amount) {
        if (level==null || level.isClientSide() || amount<=0 || tanks.heat()==0) return 0;
        int used=tanks.draw(amount,maxHeat(side),level.getGameTime());
        if (used>0) setChanged();
        return used;
    }
    @Override public int drawHeat(int amount) {
        return drawHeat(Side.valueOf(getBlockState().getValue(FACING).name()),amount);
    }
    @Override Component status() {
        return getDefaultName().copy().append(" · "+tanks.input()+" → "+tanks.output()
                +" mB · "+tanks.heat()+"/"+capacityPerTick()+" HU");
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("ic2Heat",tanks.heat());
        out.putInt("ic2HotCoolant",tanks.input());
        out.putInt("ic2Coolant",tanks.output());
        out.putString("ic2HotFluid",tanks.inputId());
        out.putString("ic2ColdFluid",tanks.fluidId());
    }

    @Override protected void loadAdditional(ValueInput in) {
        if (nativeTransferPending()) return;
        super.loadAdditional(in);
        tanks.restore(in.getStringOr("ic2HotFluid",HOT),in.getIntOr("ic2HotCoolant",0),
                in.getStringOr("ic2ColdFluid",COLD),in.getIntOr("ic2Coolant",0),in.getIntOr("ic2Heat",0));
    }
}
