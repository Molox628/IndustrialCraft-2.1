package ic2test.cells;

import net.minecraft.commands.arguments.IntegerArgument;
import dev.architectury.event.events.common.CommandRegistrationEvent;
import dev.architectury.event.events.common.TickEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.TagValueInput;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;

/** Test mod only. Use the same post-tick mutations as the old 1.12.2 MachineTrace. */
final class ProductionProbe {
    private static final int[] X = {2,3,4,8,12};
    private static final String[] MACHINES = {"generator","batbox","macerator","macerator","canner"};
    private static final boolean FREEZE_ON_BOOT = Files.isRegularFile(Path.of("resume-ic2-trace"));
    private static ProductionProbe active;
    private static boolean booted;
    private final ServerLevel level;
    private long lastTime;
    private int tick;
    private final ReactorTrace reactors;

    static void register() {
        // A separate command for the continuation keeps the output in ordinary test logs.
        CommandRegistrationEvent.EVENT.register((dispatcher,b,s) ->
            dispatcher.register(Commands.literal("ic2_trace")
                .then(Commands.argument("offset",IntegerArgument.integer(0,479)).executes(c -> {
                    if (active!=null) throw new IllegalStateException("Trace already running");
                    var level=c.getSource().getLevel();
                    active=new ProductionProbe(level,IntegerArgument.getInteger(c,"offset"));
                    c.getSource().sendSuccess(()->Component.literal("IC2_TRACE_STARTED"),false);
                    return 1;
                }))));
        CommandRegistrationEvent.EVENT.register((dispatcher,b,s) ->
            dispatcher.register(Commands.literal("ic2_trace_stop").executes(c -> {
                if (active==null) return 0;
                active.sample();
                int count = active.tick;
                c.getSource().sendSuccess(()->Component.literal("IC2_TRACE_STOPPED "+count),false);
                active=null;
                return 1;
            })));
        TickEvent.SERVER_PRE.register(server -> {
            if (!booted) {
                booted=true;
                if (FREEZE_ON_BOOT) server.tickRateManager().setFrozen(true);
            }
            // Read the previous tick here, after every SERVER_POST energy subscriber.
            if (active!=null) active.sample();
        });
    }

    ProductionProbe(ServerLevel level,int offset) {
        this.level=level;
        this.tick=offset;
        reactors=new ReactorTrace(level,offset);
        lastTime=level.getGameTime();
        for(int i=0;i<X.length;i++) {
            var block=BuiltInRegistries.BLOCK.getOptional(id(MACHINES[i])).orElseThrow();
            var pos=pos(i);
            if (offset==0) {
                if (!level.isEmptyBlock(pos)) throw new AssertionError("Trace site occupied "+pos);
                var state=block.defaultBlockState();
                if (i==1) state=state.setValue(FACING,Direction.EAST);
                level.setBlockAndUpdate(pos,state);
            }
            if (!level.getBlockState(pos).is(block)) throw new AssertionError("Missing "+MACHINES[i]);
        }
        if (offset==0) {
            put(0,0,new ItemStack(Items.COAL));
            put(2,0,new ItemStack(Items.COPPER_ORE));
            put(3,0,new ItemStack(Items.COPPER_ORE,2));
            put(4,0,new ItemStack(Items.COOKIE,2));
            put(4,2,stack("tin_can",2));
            add(3,30);
            add(4,800);
        }
    }
    private static Identifier id(String key) { return Identifier.fromNamespaceAndPath("ic2",key); }
    private static ItemStack stack(String id,int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(id(id)).orElseThrow(),count);
    }
    private static BlockPos pos(int index) { return new BlockPos(X[index],242,8); }
    private BlockEntity tile(int i) { return level.getBlockEntity(pos(i)); }
    private CompoundTag data(int i) { return tile(i).saveCustomOnly(level.registryAccess()); }
    private void put(int i,int slot,ItemStack stack) { ((Container)tile(i)).setItem(slot,stack); }
    private int count(int i,int slot) {
        ItemStack stack=((Container)tile(i)).getItem(slot);
        if (slot==1 && !stack.isEmpty()
                && !BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id(i==4?"filled_tin_can":"crushed_copper")))
            throw new AssertionError("Unexpected output at "+pos(i)+" "+stack);
        return stack.getCount();
    }
    private void add(int i,int amount) {
        var nbt = data(i);
        nbt.putInt("ic2Energy",nbt.getIntOr("ic2Energy",-100000)+amount);
        tile(i).loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,level.registryAccess(),nbt));
        tile(i).setChanged();
    }
    private int value(int i,String field) { return data(i).getIntOr("ic2"+field,-1); }
    private String machine(int i) {
        return "\t"+value(i,"Energy")+"\t"+value(i,"Progress")+"\t"+count(i,0)+"\t"+count(i,1);
    }
    private void sample() {
        if(tick>=480 || level.getGameTime()==lastTime) return;
        if(level.getGameTime()!=lastTime+1) throw new AssertionError("Missing world tick after "+tick);
        lastTime=level.getGameTime();
        reactors.sample(++tick);
        if(tick>440) return;
        System.out.println("IC2_TRACE_LINE "+tick+"\t"+value(0,"Fuel")+"\t"+value(0,"Energy")+"\t"
                +value(1,"Energy")+machine(2));
        System.out.println("IC2_TRACE_SLOTS "+tick+machine(3)+machine(4)+"\t"+count(4,2));
        switch(tick) {
            case 15 -> put(4,2,stack("tin_can",1));
            case 20 -> {
                put(4,2,stack("tin_can",4));
                add(3,1000);
                add(4,820);
            }
            case 35 -> put(3,1,stack("crushed_copper",63));
            case 45 -> put(3,1,stack("crushed_copper",62));
            case 230 -> put(4,0,ItemStack.EMPTY);
            case 235 -> put(4,0,new ItemStack(Items.COOKIE));
            case 360 -> put(3,1,ItemStack.EMPTY);
            case 420 -> add(4,80);
        }
    }
}
