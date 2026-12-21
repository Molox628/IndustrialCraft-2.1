package ic2test.cells;

import ic2.port.fluids.NativeCells;
import ic2.port.transport.FluidSlots;
import ic2.port.transport.Reservoir;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;

/** Replay exact EmptyFullToOutput traces sampled from IC2 Experimental. */
final class CellSlotProbe {
    private static final Component LABEL=Component.literal("Slot test shell");
    private static final NativeCells CELLS=NativeCells.resolve();

    private static String result(ItemStack stack, Fluid fluid) {
        if (stack.isEmpty()) return "0\t0";
        var state=CELLS.read(stack);
        if (state==null || !state.patch().isEmpty() || state.amount()>0 && state.fluid()!=fluid
                || !LABEL.equals(stack.get(DataComponents.CUSTOM_NAME)))
            throw new AssertionError("Cell contents changed "+stack);
        return stack.getCount()+"\t"+state.amount();
    }

    static void verify(ServerLevel level) {
        int rows=0;
        try(var reader=new BufferedReader(new InputStreamReader(
                CellSlotProbe.class.getResourceAsStream("cells.tsv"),StandardCharsets.UTF_8))) {
            reader.readLine();
            for(String line;(line=reader.readLine())!=null;) {
                String[] f=line.split("\t");
                var fluid=BuiltInRegistries.FLUID.getOptional(Identifier.parse(f[0])).orElseThrow();
                int start=Integer.parseInt(f[2]),limit=Integer.parseInt(f[4]);
                boolean fill=Boolean.parseBoolean(f[3]);
                var shell=new ItemStack(CELLS.empty());
                shell.set(DataComponents.CUSTOM_NAME,LABEL);
                var input=CELLS.write(shell,fluid,DataComponentPatch.EMPTY,start).copyWithCount(Integer.parseInt(f[1]));
                var slots=new SimpleContainer(input.copy(),ItemStack.EMPTY);
                var tank=new Reservoir(2000);
                int initial=fill?limit:tank.capacity-limit;
                tank.restore(f[0],initial);
                FluidSlots.process(slots,0,fill,tank);
                int amount=fill?initial-tank.amount():tank.amount()-initial;
                String actual=String.join("\t",f[0],f[1],f[2],f[3],f[4],""+amount,result(slots.getItem(0),fluid),
                        result(slots.getItem(1),fluid));
                if (!actual.equals(line) || tank.amount()>0 && !f[0].equals(tank.fluidId()))
                    throw new AssertionError("IC2 cell reference "+line+" got "+actual);
                if (!slots.getItem(1).isEmpty()) {
                    var full=new SimpleContainer(input.copy(),new ItemStack(Items.STONE,64));
                    tank.restore(f[0],initial);
                    FluidSlots.process(full,0,fill,tank);
                    if (!ItemStack.matches(input,full.getItem(0)) || tank.amount()!=initial || full.getItem(1).getCount()!=64)
                        throw new AssertionError("Blocked return "+line);
                }
                rows++;
            }
        } catch (java.io.IOException e) { throw new AssertionError(e); }
        if (rows!=672) throw new AssertionError("Missing cell traces "+rows);
        var foreign=BuiltInRegistries.FLUID.getOptional(Identifier.parse("ic2_cell_probe:sample")).orElseThrow();
        if (CELLS.addonCells().map(CELLS::read).filter(c -> c.fluid()==foreign && c.amount()==1000
                && c.patch().isEmpty()).count()!=1) throw new AssertionError("Creative add-on cells");
        var tank=new Reservoir(2000);
        var slots=new SimpleContainer(new ItemStack(CELLS.empty()),ItemStack.EMPTY);
        tank.restore("ic2_cell_probe:sample",377);
        FluidSlots.process(slots,0,true,tank);
        if (tank.amount()!=0 || CELLS.read(slots.getItem(0)).amount()!=377) throw new AssertionError("Add-on partial");
        tank.restore("ic2_cell_probe:sample",623);
        FluidSlots.process(slots,0,true,tank);
        var full=CELLS.read(slots.getItem(1));
        if (!slots.getItem(0).isEmpty() || full==null || full.amount()!=1000 || full.fluid()!=foreign || tank.amount()!=0)
            throw new AssertionError("Add-on full");
        slots.setItem(0,slots.removeItemNoUpdate(1));
        FluidSlots.process(slots,0,false,tank);
        if (!slots.getItem(1).is(CELLS.empty()) || tank.amount()!=1000) throw new AssertionError("Add-on tank");
        var marked=CELLS.write(slots.removeItemNoUpdate(1),foreign,TankProbe.PATCH,377);
        slots.setItem(0,marked.copy());
        for (boolean fill:new boolean[]{true,false}) {
            FluidSlots.process(slots,0,fill,tank);
            if (!ItemStack.matches(marked,slots.getItem(0)) || !slots.getItem(1).isEmpty() || tank.amount()!=1000)
                throw new AssertionError("Stripped components");
        }
        System.out.println("IC2_CELL_SLOTS_PASS "+rows);
    }
}
