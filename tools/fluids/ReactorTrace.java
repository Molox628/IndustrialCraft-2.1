package ic2test.cells;

import ic2.port.reactor.ReactorEntity;
import java.util.StringJoiner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/** Nine real three-column cores running in the same world as the production trace. */
final class ReactorTrace {
    private record Fixture(String name, String layout) {}
    private static final Fixture[] CASES = {
        new Fixture("vertical", "uranium_fuel_rod,-,-,dual_uranium_fuel_rod"),
        new Fixture("rowBoundary", "-,-,uranium_fuel_rod,uranium_fuel_rod"),
        new Fixture("splitThreeWays", "heat_storage,uranium_fuel_rod,heat_storage,-,heat_storage"),
        new Fixture("cross", "-,heat_storage,-,heat_storage,quad_uranium_fuel_rod,heat_storage,-,heat_storage"),
        new Fixture("hullCooling", "dual_uranium_fuel_rod,-,reactor_heat_vent"),
        new Fixture("componentCooling", "dual_uranium_fuel_rod,heat_storage,component_heat_vent,heat_vent,heat_vent,heat_storage"),
        new Fixture("exchange", "uranium_fuel_rod,heat_exchanger,heat_storage"),
        new Fixture("coupled", "uranium_fuel_rod,dual_uranium_fuel_rod,heat_storage,heat_storage,heat_exchanger,heat_vent"),
        new Fixture("burnout", "quad_uranium_fuel_rod,heat_vent")
    };
    private final ServerLevel level;
    private final String[] previous = new String[CASES.length];

    ReactorTrace(ServerLevel level, int offset) {
        this.level = level;
        for (int i=0; i<CASES.length; ++i) {
            var p = pos(i);
            if (offset==0) {
                if (!level.isEmptyBlock(p) || !level.isEmptyBlock(p.west()))
                    throw new AssertionError("Occupied reactor site "+p);
                var block=BuiltInRegistries.BLOCK.getOptional(id("nuclear_reactor")).orElseThrow();
                level.setBlockAndUpdate(p,block.defaultBlockState());
                var items=CASES[i].layout.split(",");
                for (int k=0; k<items.length; ++k) {
                    if (items[k].equals("-")) continue;
                    var item=BuiltInRegistries.ITEM.getOptional(id(items[k])).orElseThrow();
                    core(i).setItem(slot(k),new ItemStack(item));
                }
                power(i,true);
            } else {
                previous[i]=state(i,offset);
            }
        }
    }

    private static Identifier id(String key) { return Identifier.fromNamespaceAndPath("ic2",key); }
    private static BlockPos pos(int i) { return new BlockPos(8,246+i*3,8); }
    private static int slot(int k) { return (k/3)*9+k%3; }
    private ReactorEntity core(int i) { return (ReactorEntity)level.getBlockEntity(pos(i)); }
    private void power(int i, boolean enabled) {
        level.setBlockAndUpdate(pos(i).west(),(enabled ? Blocks.REDSTONE_BLOCK : Blocks.AIR).defaultBlockState());
    }

    private String state(int i,int tick) {
        var core=core(i);
        var data=core.saveCustomOnly(level.registryAccess());
        if(data.getIntOr("ic2Phase",-1)!=tick%20 || core.fluidCooled())
            throw new AssertionError("Reactor timing at "+tick+" "+CASES[i].name+" "+data);
        var layout=CASES[i].layout.split(",");
        var wear=new StringJoiner(",");
        for(int k=0; k<54; k++) {
            var stack=core.getItem(k);
            int index=k/9*3+k%9;
            if(k%9>=3 || index>=layout.length) {
                if (!stack.isEmpty()) throw new AssertionError("Unexpected item at "+k+" in "+CASES[i]);
                continue;
            }
            if (stack.isEmpty()) wear.add("-");
            else {
                if (stack.getCount()!=1 || !BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id(layout[index])))
                    throw new AssertionError("Unexpected item at "+k+" in "+CASES[i]+" "+stack);
                wear.add(Integer.toString(stack.getDamageValue()));
            }
        }
        double eu=core.euPerTick();
        if (!Double.isFinite(eu) || eu!=(int)eu) throw new AssertionError("Fractional output "+eu);
        if (!data.contains("ic2Enabled")) throw new AssertionError("Missing power state "+pos(i));
        return data.getBooleanOr("ic2Enabled",false)+"\t"+(int)eu+"\t"+core.heat()+"\t"+CASES[i].layout+"\t"+wear;
    }

    void sample(int tick) {
        for(int i=0; i<CASES.length; ++i) {
            var snapshot=state(i,tick);
            if (tick%20==1) {
                System.out.println("IC2_TRACE_CORE "+CASES[i].name+"\t"+(1+tick/20)+"\t20\t"+snapshot);
                previous[i]=snapshot;
            } else if (!snapshot.equals(previous[i])) {
                throw new AssertionError("Unexpected mid-cycle change "+CASES[i].name+" tick "+tick+" "+snapshot);
            }
            if (tick==160 || tick==400) power(i,false);
            if (tick==240) power(i,true);
        }
    }
}
