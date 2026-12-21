package ic2.port.generation;

import ic2.api.transport.FluidPort;
import ic2.port.IndustrialInventory;
import ic2.port.MachineContainers;
import ic2.port.config.ExperimentalConfig;
import ic2.port.energy.EnergizedItem;
import ic2.port.logic.Machine;
import ic2.port.steam.SteamMachine;
import ic2.port.transport.FluidSlots;
import ic2.port.transport.Upgrades;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import static ic2.port.generation.GeneratorMenu.Reading.*;
import static ic2.port.steam.SteamMachine.Type.*;

/** Physical slots are independent of menu order. Old extra slots are recoverable by hand only. */
public abstract class GeneratorInventory extends IndustrialInventory implements GeneratorMenu.Source, FluidPort {
    // RTGenerator inherits the base generator's charge slot but leaves it out of its GUI XML.
    private static final GeneratorLayout.Cell RT_CHARGE=new GeneratorLayout.Cell(8,0,0,"charge");

    protected GeneratorInventory(BlockEntityType<?> type,BlockPos pos,BlockState state,int rows) {
        super(type,pos,state,rows);
    }
    @Override protected final AbstractContainerMenu createMenu(int id, Inventory player) {
        return GeneratorMenu.server(id,player,this);
    }
    protected final GeneratorLayout.Cell cell(int slot) {
        String name=generatorName();
        if (slot==RT_CHARGE.index() && name.equals("rt_generator")) return RT_CHARGE;
        var layout=GeneratorLayout.all().get(name);
        if (layout!=null) for (var cell:layout.cells()) if (cell.index()==slot) return cell;
        return null;
    }
    protected final boolean swap(int input,int output,String id) {
        if (id.isEmpty() || getItem(input).isEmpty()) return false;
        var product=getItem(input).transmuteCopy(stack(id,1).getItem(),1);
        if (input==output) {
            if (getItem(input).getCount()!=1) return false;
            setItem(input,product);
        } else {
            if (!fits(output,product)) return false;
            removeItem(input,1);
            add(output,product);
        }
        setChanged();
        return true;
    }

    private static boolean module(String name,ItemStack stack) {
        String id=key(stack);
        if (id.equals("ic2:transformer_upgrade")) return name.equals("condenser");
        if (id.equals("ic2:fluid_ejector_upgrade")) return true;
        if (id.equals("ic2:fluid_pulling_upgrade")) return !name.equals("solar_distiller");
        return Upgrades.isItemModule(stack) && (!name.equals("steam_kinetic_generator") || Upgrades.isItemPuller(stack));
    }
    protected final void operate(int slot) {
        ItemStack stack=getItem(slot);
        if (stack.isEmpty() || !module(generatorName(),stack)) return;
        if (Upgrades.isItemModule(stack)) Upgrades.operate(level,worldPosition,this,slot);
        else if (!key(stack).equals("ic2:transformer_upgrade")) MachineContainers.fluidUpgrade(level,worldPosition,this,stack);
    }

    protected static int fuelTime(ItemStack item) {
        if (item.isEmpty()) return 0;
        int ordinary=Machine.fuelTime(key(item));
        return ordinary>0 ? ordinary : MachineContainers.filledCanTime(item);
    }

    /** Match IC2's broad liquid-slot admission separately from the actual tank transfer. */
    static boolean accepts(String name,GeneratorLayout.Cell cell,ItemStack stack,int tier,String current) {
        if (stack.isEmpty() || cell==null || cell.output()) return false;
        String id=key(stack);
        return switch (cell.role()) {
            case "charge","discharge" -> EnergizedItem.accepts(stack,tier,cell.role().equals("discharge"));
            case "rod" -> id.equals("ic2:rtg_pellet");
            case "motor" -> id.equals("ic2:electric_motor");
            case "vent" -> id.equals("ic2:heat_vent");
            case "turbine" -> id.equals("ic2:steam_turbine");
            case "upgrade" -> module(name,stack);
            case "fuel" -> fuelTime(stack)>0;
            case "water" -> (id.equals("ic2:water_cell") || id.equals("minecraft:water_bucket"))
                    && FluidSlots.accepts(stack,false,SteamMachine.WATER);
            case "empty" -> FluidSlots.accepts(stack,true,"");
            case "fluidSlot" -> {
                String fluid=FluidSlots.contents(stack);
                if (fluid.isEmpty() || !FluidSlots.accepts(stack,false,fluid)) yield false;
                yield switch (name) {
                    case "geo_generator" -> current.isEmpty() || current.equals(fluid);
                    case "stirling_kinetic_generator" -> !current.equals("ic2:coolant") && fluid.equals(SteamMachine.WATER);
                    case "solar_distiller" -> fluid.equals(SteamMachine.WATER);
                    case "fermenter" -> fluid.equals(SteamMachine.BIOMASS);
                    case "semifluid_generator" -> SteamMachine.accepts(SEMIFLUID_GENERATOR,fluid);
                    case "fluid_heat_generator" -> SteamMachine.accepts(FLUID_HEAT_GENERATOR,fluid);
                    default -> false;
                };
            }
            default -> false;
        };
    }
    @Override public final boolean canPlaceItem(int slot,ItemStack item) {
        if (item.isEmpty()) return false;
        var cell=cell(slot);
        if (cell==null) return false;
        String fluid=cell.role().equals("fluidSlot")?GeneratorMenu.decode(reading(INPUT_ID)):"";
        return accepts(generatorName(),cell,item,reading(TIER),fluid);
    }
    static boolean external(GeneratorLayout.Cell cell) {
        return cell!=null && switch (cell.role()) {
            case "upgrade","discharge","recover" -> false;
            case "water" -> ExperimentalConfig.flag("balance/watermillAutomation",false);
            default -> true;
        };
    }
    @Override public final int[] getSlotsForFace(Direction face) {
        return java.util.stream.IntStream.range(0,getContainerSize()).filter(i->external(cell(i))).toArray();
    }
    @Override public final boolean canPlaceItemThroughFace(int slot,ItemStack stack,Direction face) {
        var cell=cell(slot);
        if (!external(cell) || !canPlaceItem(slot,stack) || cell.maxCount()==1 && !getItem(slot).isEmpty()) return false;
        if (preferred(cell,face)) return true;
        for (int i=0;i<getContainerSize();i++) {
            if (i==slot) continue;
            var other=cell(i);
            if (external(other) && preferred(other,face) && canPlaceItem(i,stack)) return false;
        }
        return true;
    }
    private boolean extractable(GeneratorLayout.Cell cell,ItemStack item) {
        if (!external(cell) || item.isEmpty()) return false;
        return cell.output() || cell.role().equals("charge") || cell.role().equals("water")
                || !canPlaceItem(cell.index(),item);
    }
    private boolean preferred(GeneratorLayout.Cell cell,Direction face) {
        return switch (cell.role()) {
            case "output","empty" -> face==Direction.DOWN;
            case "fuel" -> face!=Direction.DOWN && face!=Direction.UP;
            case "fluidSlot" -> !generatorName().equals("geo_generator") && face==Direction.UP;
            default -> face==Direction.UP;
        };
    }
    @Override public final boolean canTakeItemThroughFace(int slot,ItemStack item,Direction face) {
        var target=cell(slot);
        if (!extractable(target,item)) return false;
        if (preferred(target,face)) return true;
        // Preferred sides break ties between occupied outputs.
        for (int i=0;i<getContainerSize();i++) {
            if (i==slot || getItem(i).isEmpty()) continue;
            var other=cell(i);
            if (extractable(other,getItem(i)) && preferred(other,face)) return false;
        }
        return true;
    }
}
