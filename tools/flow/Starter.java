package ic2test.start;

import dev.architectury.event.events.common.TickEvent;
import ic2.api.transport.FluidPort;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.core.registries.BuiltInRegistries;

/** Observe a frozen fixture after every world tick. No transfer is committed here. */
final class Starter {
    private final List<Lane> lanes = new ArrayList<>();
    private long first = -1, previous = -1;
    private boolean ended;
    private PrintWriter log;
    private static final String UU = "ic2:uu_matter";

    record Lane(String name, List<BlockPos> tanks, List<BlockPos> pipes, BlockPos sink) {}

    static void register() {
        if (!Files.exists(Path.of("probe.scratch"))) return;
        var observer = new Starter();
        TickEvent.SERVER_POST.register(server -> observer.record(server.overworld()));
    }

    private static void check(boolean truth, Object message) {
        if (!truth) throw new AssertionError(message);
    }

    private static void installed(ServerLevel w, BlockPos p, int slot, String expected) {
        var stack=((Container)w.getBlockEntity(p)).getItem(slot);
        check(stack.getCount()==1 && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(expected),p);
    }

    private void setup(ServerLevel w) throws IOException {
        log=new PrintWriter(Files.newBufferedWriter(Path.of("readings.tsv")));
        log.println("tick\tlayout\tgenerators_mB\tpipes_mB\treplicator_mB\ttotal_mB\tsources\tsegments");
        for(String row: Files.readAllLines(Path.of("layouts.tsv"))) {
            String[] f=row.split("\t");
            String key=f[0];
            int z=Integer.parseInt(f[1]),n=Integer.parseInt(f[2]);
            boolean eject=Boolean.parseBoolean(f[3]),cover=Boolean.parseBoolean(f[4]);
            int base=key.startsWith("all_")?100:200;
            var tanks = new ArrayList<BlockPos>();
            var pipes = new ArrayList<BlockPos>();
            for(int x=1;x<=(n==32?15:1);x+=2) {
                BlockPos origin=new BlockPos(x,base-1,z);
                tanks.add(origin);
                if(eject) installed(w,origin,5,"ic2:fluid_ejector_upgrade");
                if(cover) installed(w,origin.above(),0,"ic2:pump_lv_cover");
            }
            for(int i=0;i<n;i++)pipes.add(new BlockPos(1+Math.min(i,14),base+Math.max(i-14,0),z));
            if(key.startsWith("all_"))
                for(int i=1;i<pipes.size();i++)
                    if(!key.equals("all_spaced")||i%4==0)installed(w,pipes.get(i),i<=14?4:0,"ic2:pump_lv_cover");
            var sink=(n==0?tanks.getFirst():pipes.getLast()).above();
            lanes.add(new Lane(key,tanks,pipes,sink));
        }
        first=w.getGameTime();
        previous=first-1;
    }

    private static long amount(ServerLevel w,BlockPos p) {
        var tile=w.getBlockEntity(p);
        check(tile!=null&&!tile.isRemoved()&&tile instanceof FluidPort,p);
        var port=(FluidPort)tile;
        long a=port.drain(UU,64000,true);
        check(a>=0 && a<=16000 && (a==0 || UU.equals(port.fluidId())),p);
        return a;
    }

    private static long sum(ServerLevel w,List<BlockPos> positions,StringJoiner volumes){
        long sum=0;
        for(var p:positions){
            var amount=amount(w,p);
            volumes.add(""+amount);
            sum+=amount;
        }
        return sum;
    }

    private void record(ServerLevel world) {
        if(ended || (log==null&&!Files.exists(Path.of("begin.scratch"))))return;
        try {
            if(log==null)setup(world);
            long now=world.getGameTime();
            if(now==previous)return;
            check(now==previous+1,"missed world tick "+now);
            previous=now;
            long step=now-first;
            for(Lane lane:lanes) {
                StringJoiner a=new StringJoiner(","),b=new StringJoiner(",");
                long sources=sum(world,lane.tanks(),a),segments=sum(world,lane.pipes(),b),sink=amount(world,lane.sink());
                long total=sources+segments+sink;
                check(total==1038,"balance "+lane.name()+" "+step+" "+total);
                log.println(String.join("\t", ""+step,lane.name(),""+sources,""+segments,""+sink,""+total,a.toString(),b.toString()));
            }
            if(step==0)System.out.println("IC2_FLOW_READY");
            if(step==6000){
                log.close();
                check(!log.checkError(),"log not saved");
                ended=true;
                System.out.println("IC2_FLOW_DONE");
            }
        } catch(Throwable e){
            e.printStackTrace();
            if(log!=null)log.close();
            ended=true;
            System.out.println("IC2_FLOW_FAIL");
        }
    }
}
