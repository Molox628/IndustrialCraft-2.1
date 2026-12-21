package ic2.legacy;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;

/** Observe the real 1.12.2 cell helper and both outputs used by liquid processing slots. */
@Mod(modid="ic2_cell_reference",name="IC2 container observations",version="1",dependencies="required-after:ic2",
        acceptableRemoteVersions="*",serverSideOnly=true)
public final class LegacyCellProbe {
    private Method count,content,kind;

    private String describe(Object stack,Object type) throws Exception {
        if (stack == null || (int)count.invoke(stack)==0) return "0\t0";
        Object fluid=content.invoke(null,stack);
        if(fluid!=null && kind.invoke(fluid)!=type) throw new AssertionError("Changed fluid");
        return count.invoke(stack)+"\t"+(fluid==null?0:fluid.getClass().getField("amount").getInt(fluid));
    }

    @Mod.EventHandler public void start(FMLServerStartedEvent event) throws Exception {
        if (!Files.isRegularFile(Paths.get("crafting.scratch"))) throw new AssertionError("External world");
        Class<?> item=Class.forName("ic2.core.ref.ItemName");
        Class<?> kindId=Class.forName("ic2.core.ref.FluidName");
        Class<?> fluid=Class.forName("net.minecraftforge.fluids.Fluid");
        Class<?> registry=Class.forName("net.minecraftforge.fluids.FluidRegistry");
        Class<?> fs=Class.forName("net.minecraftforge.fluids.FluidStack");
        Class<?> stack=Class.forName("net.minecraft.item.ItemStack");
        Class<?> policy=Class.forName("ic2.api.util.FluidContainerOutputMode");
        Class<?> util=Class.forName("ic2.core.util.LiquidUtil");
        Object out=policy.getField("EmptyFullToOutput").get(null);
        Object cell=item.getField("fluid_cell").get(null);
        Method fill=util.getMethod("fillContainer",stack,fs,policy);
        Method drain=util.getMethod("drainContainer",stack,fluid,int.class,policy);
        Method set=stack.getMethod("func_190920_e",int.class);
        count=stack.getMethod("func_190916_E");
        kind=fs.getMethod("getFluid");
        content=Class.forName("net.minecraftforge.fluids.FluidUtil").getMethod("getFluidContained",stack);
        List<String> rows=new ArrayList<>();
        rows.add("fluid\tcount\tstart\tfill\tlimit\tmoved\tleft\tleftMb\tout\toutMb");
        for(String name:new String[]{"water","lava","coolant","steam","uu_matter","weed_ex"}) {
            boolean plain=name.equals("water")||name.equals("lava");
            String id=(plain?"minecraft:":"ic2:")+name;
            Object type=plain?registry.getField(name.toUpperCase(java.util.Locale.ROOT)).get(null)
                    :kindId.getMethod("getInstance").invoke(kindId.getField(name).get(null));
            for(int start:new int[]{0,1,377,999,1000,-1,-1000}) {
                int n=start<0?2:1;
                int initial=start==-1?0:Math.abs(start);
                for(boolean filling:new boolean[]{false,true}) for(int limit:new int[]{0,1,376,377,623,999,1000,1500}) {
                    Object source=item.getMethod("getItemStack").invoke(cell);
                    if(initial>0) {
                        Object op=fill.invoke(null,source,fs.getConstructor(fluid,int.class).newInstance(type,initial),out);
                        source=op.getClass().getField(initial==1000?"extraOutput":"inPlaceOutput").get(op);
                    }
                    set.invoke(source,n);
                    Object op=filling?fill.invoke(null,source,fs.getConstructor(fluid,int.class).newInstance(type,limit),out)
                            :drain.invoke(null,source,type,limit,out);
                    int amount=op==null?0:fs.getField("amount").getInt(op.getClass().getField("fluidChange").get(op));
                    Object left=op==null?source:op.getClass().getField("inPlaceOutput").get(op);
                    Object extra=op==null?null:op.getClass().getField("extraOutput").get(op);
                    rows.add(id+"\t"+n+"\t"+initial+"\t"+filling+"\t"+limit+"\t"+amount+"\t"
                            +describe(left,type)+"\t"+describe(extra,type));
                }
            }
        }
        // Test real InvSlotConsumableLiquid and its 2 B heat exchanger input, in addition to the utility table.
        Class<?> heat=Class.forName("ic2.core.block.machine.tileentity.TileEntityLiquidHeatExchanger");
        Class<?> inv=Class.forName("ic2.core.block.invslot.InvSlot");
        Class<?> liquid=Class.forName("ic2.core.block.invslot.InvSlotConsumableLiquid");
        Class<?> output=Class.forName("ic2.core.block.invslot.InvSlotOutput");
        Class<?> storage=Class.forName("net.minecraftforge.fluids.IFluidTank");
        Object hot=kindId.getMethod("getInstance").invoke(kindId.getField("hot_coolant").get(null));
        for(int amount:new int[]{0,999,1000,1500,1999,2000}) {
            Object machine=heat.getConstructor().newInstance();
            Object tank=heat.getField("inputTank").get(machine);
            Object slot=heat.getField("hotfluidinputSlot").get(machine);
            Object result=heat.getField("hotoutputSlot").get(machine);
            Object source=item.getMethod("getItemStack").invoke(cell);
            Object op=fill.invoke(null,source,fs.getConstructor(fluid,int.class).newInstance(hot,1000),out);
            inv.getMethod("put",stack).invoke(slot,op.getClass().getField("extraOutput").get(op));
            if(amount!=0) storage.getMethod("fill",fs,boolean.class).invoke(tank,
                    fs.getConstructor(fluid,int.class).newInstance(hot,amount),true);
            liquid.getMethod("processIntoTank",storage,output).invoke(slot,tank,result);
            int stored=(int)storage.getMethod("getFluidAmount").invoke(tank);
            String left=describe(inv.getMethod("get").invoke(slot),hot);
            String extra=describe(inv.getMethod("get").invoke(result),hot);
            System.out.println("IC2_EXCHANGE_MEASURE "+amount+" "+stored+" "+left+" "+extra);
            if(stored!=Math.min(amount+1000,2000) || !left.equals(amount<=1000?"0\t0":"1\t"+(amount-1000))
                    || !extra.equals(amount<=1000?"1\t0":"0\t0")) throw new AssertionError("Exchanger "+amount);
        }
        Files.write(Paths.get("cells.tsv"),rows,StandardCharsets.UTF_8);
        Files.createFile(Paths.get("crafting.pass"));
    }
}
