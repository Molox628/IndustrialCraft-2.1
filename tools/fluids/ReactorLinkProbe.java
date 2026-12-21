package ic2test.cells;

import dev.architectury.event.events.common.CommandRegistrationEvent;
import ic2.api.energy.EnergyNet;
import ic2.api.transport.FluidPort;
import ic2.port.transport.ItemNeighbors;
import java.util.List;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.AABB;

import static ic2test.cells.TankProbe.*;

/** Exercise live proxies, not detached inventories, with an actual vanilla hopper and native storage. */
final class ReactorLinkProbe<H,T> {
    private static final int BASE=96;
    private static ReactorLinkProbe<?,?> current;
    private final TankProbe<H,T> api;
    private final ServerLevel level;
    private int edge,step;
    private BlockPos center,port,hatch,chamber;
    private BlockEntity oldCore,anchorPort;
    private H portView,coreView,chamberView;
    private WorldlyContainer hatchItems,chamberItems;

    private ReactorLinkProbe(TankProbe<H,T> api, ServerLevel level) {
        this.api=api;
        this.level=level;
    }

    static void arm(TankProbe<?,?> api, ServerLevel level) {
        current=new ReactorLinkProbe<>(api,level);
    }

    static void register() {
        CommandRegistrationEvent.EVENT.register((dispatcher, build, selection) -> {
            for (int i=0;i<=10;i++) {
                int phase=i;
                dispatcher.register(Commands.literal("ic2_port_range_"+i).executes(context -> {
                    var source=context.getSource();
                    if (source.getEntity()!=null || current==null || current.level!=source.getLevel()
                            || current.step!=phase) return 0;
                    try {
                        if (!current.ready()) {
                            source.sendSuccess(()->Component.literal("IC2_PORT_RANGE_WAIT_"+phase),false);
                            return 0;
                        }
                        current.advance();
                        if (phase==10) current=null;
                    } catch (AssertionError | RuntimeException e) {
                        e.printStackTrace();
                        source.sendFailure(Component.literal("IC2_PORT_RANGE_FAIL "+e));
                        return 0;
                    }
                    source.sendSuccess(()->Component.literal("IC2_PORT_RANGE_PASS_"+phase),false);
                    return 1;
                }));
            }
        });
    }

    private static WorldlyContainer slots(ServerLevel level,BlockPos at,int size) {
        var found=HopperBlockEntity.getContainerAt(level,at);
        check(found instanceof WorldlyContainer && found.getContainerSize()==size,"slots at "+at+" got "+found);
        return (WorldlyContainer)found;
    }

    private static void discard(WorldlyContainer view,String where) {
        check(view.getContainerSize()==0 && view.isEmpty() && view.getItem(0).isEmpty()
                && view.getSlotsForFace(Direction.UP).length==0,"retained slots "+where);
        view.setItem(2,new ItemStack(item("heat_vent")));
        check(view.removeItem(0,1).isEmpty() && view.removeItemNoUpdate(0).isEmpty(),"stale extraction "+where);
        view.clearContent();
    }

    static void hoppers(ServerLevel level,BlockPos center) {
        var top=center.above(2);
        var bottom=center.below(2);
        var input=top.above();
        var output=bottom.below();
        check(level.isEmptyBlock(input) && level.isEmptyBlock(output),"hopper fixture occupied");
        var core=(Container)level.getBlockEntity(center);
        var component=item("heat_vent");
        var hatch=block("reactor_access_hatch").defaultBlockState();
        var casing=block("reactor_vessel").defaultBlockState();
        try {
            level.setBlockAndUpdate(top,hatch);
            level.setBlockAndUpdate(bottom,hatch);
            var view=slots(level,top,58);
            var chamber=slots(level,center.above(),58);
            check(view.canPlaceItem(0,new ItemStack(component))
                    && !view.canPlaceItem(0,new ItemStack(Items.COBBLESTONE)),"hatch item filter");
            level.setBlockAndUpdate(input,Blocks.HOPPER.defaultBlockState());
            var feed=(HopperBlockEntity)level.getBlockEntity(input);
            feed.setItem(0,new ItemStack(component));
            tick(level,input,feed.getType());
            check(feed.isEmpty() && core.getItem(0).is(component)
                    && view.getItem(0).is(component) && chamber.getItem(0).is(component),"hopper to reactor hatch");
            feed.setItem(0,new ItemStack(component));
            check(ItemNeighbors.dispatch(level,input,Direction.DOWN,feed,0,1,true)==1
                    && feed.isEmpty() && core.getItem(1).is(component),"IC2 to reactor hatch");
            core.setItem(56,new ItemStack(Items.BUCKET));
            check(!chamber.canTakeItemThroughFace(0,chamber.getItem(0),Direction.DOWN)
                    && view.canTakeItemThroughFace(0,view.getItem(0),Direction.NORTH),"reactor output priority");
            for (var expected:List.of(Items.BUCKET,component,component)) {
                level.setBlockAndUpdate(output,Blocks.HOPPER.defaultBlockState());
                var receiver=(HopperBlockEntity)level.getBlockEntity(output);
                tick(level,output,receiver.getType());
                check(receiver.removeItemNoUpdate(0).is(expected) && receiver.isEmpty(),"hopper pickup "+expected);
                level.setBlockAndUpdate(output,Blocks.AIR.defaultBlockState());
            }
            check(core.isEmpty(),"duplicate hatch contents");
            core.setItem(1,new ItemStack(component));
            level.setBlockAndUpdate(top,casing);
            level.setBlockAndUpdate(top,hatch);
            discard(view,"replaced hatch");
            check(core.countItem(component)==1 && slots(level,top,58).getItem(1).is(component),
                    "hatch replacement modified the reactor");
            core.removeItemNoUpdate(1);
        } finally {
            level.setBlockAndUpdate(input,Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(output,Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(top,casing);
            level.setBlockAndUpdate(bottom,casing);
        }
    }

    static void removal(ServerLevel level,BlockPos center) {
        var top=center.above();
        var range=new AABB(center).inflate(2);
        var outer=item("heat_vent");
        var inner=item("reactor_heat_vent");
        for (boolean process : new boolean[]{false,true}) {
            var existing=level.getEntitiesOfClass(ItemEntity.class,range);
            check(existing.stream().noneMatch(e -> e.getItem().is(outer) || e.getItem().is(inner)),
                    "vent already in fixture");
            try {
                level.setBlockAndUpdate(center,block("nuclear_reactor").defaultBlockState());
                level.setBlockAndUpdate(top,block("reactor_chamber").defaultBlockState());
                var core=level.getBlockEntity(center);
                var items=(Container)core;
                // One chamber gives four visible columns. The second row still starts at physical index 9.
                var view=slots(level,top,28);
                view.setItem(3,new ItemStack(outer));
                view.setItem(4,new ItemStack(inner));
                check(items.getItem(3).is(outer) && items.getItem(9).is(inner),"compact reactor indices");
                level.setBlockAndUpdate(top,Blocks.AIR.defaultBlockState());
                discard(view,"removed chamber");
                check(items.countItem(outer)==1 && items.countItem(inner)==1,"chamber owned reactor stacks");
                if (process) {
                    tick(level,center,core.getType());
                    // A simulation pass ejects the inaccessible column. Re-reading this save must not restore it.
                    for (int i=0;i<2;i++) update(level,center,tag->{});
                    check(items.countItem(outer)==0 && items.getItem(9).is(inner),"reactor shrink after reload");
                }
                // Also test removing both blocks in the same tick, before the reactor has run a single pass.
                level.setBlockAndUpdate(center,Blocks.AIR.defaultBlockState());
                discard(view,"removed core");
                for (var part : List.of(outer,inner)) {
                    int count=level.getEntitiesOfClass(ItemEntity.class,range).stream()
                            .filter(e -> e.getItem().is(part)).mapToInt(e -> e.getItem().getCount()).sum();
                    check(count==1,"reactor drop "+part+" after pass="+process+" count="+count);
                }
            } finally {
                level.setBlockAndUpdate(top,Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(center,Blocks.AIR.defaultBlockState());
                for (var entity : level.getEntitiesOfClass(ItemEntity.class,range))
                    if (entity.getItem().is(outer) || entity.getItem().is(inner)) entity.discard();
            }
        }
    }

    private boolean loaded(int x) {
        return level.getChunkSource().getChunkNow(x,BASE)!=null;
    }

    private void prepare() {
        edge=BASE;
        while (edge<BASE+10 && loaded(edge)) edge++;
        check(edge>BASE && edge<BASE+10,"no remote load boundary");
        // Keep the chamber, hatch and port in the outermost loaded chunk. The core is east of it.
        center=new BlockPos(edge<<4,272,(BASE<<4)+8);
        port=center.west(2);
        hatch=port.south();
        chamber=center.west();
        level.setChunkForced(edge,BASE,true);
    }

    private List<BlockPos> box() {
        return BlockPos.betweenClosedStream(center.offset(-2,-2,-2),center.offset(2,2,2))
                .map(BlockPos::immutable).toList();
    }

    private void build() {
        check(loaded(edge) && level.shouldTickBlocksAt(center),"remote core not loaded");
        var casing=block("reactor_vessel").defaultBlockState();
        var attached=block("reactor_chamber").defaultBlockState();
        for (var p:box()) check(level.isEmptyBlock(p),"remote area occupied "+p);
        level.setBlockAndUpdate(center,block("nuclear_reactor").defaultBlockState());
        for (var side:Direction.values()) level.setBlockAndUpdate(center.relative(side),attached);
        for (var p:box()) if (p.distChessboard(center)==2) level.setBlockAndUpdate(p,casing);
        level.setBlockAndUpdate(port,block("reactor_fluid_port").defaultBlockState());
        level.setBlockAndUpdate(hatch,block("reactor_access_hatch").defaultBlockState());
        update(level,center,tag->{ tag.putInt("ic2Coolant",777); tag.putInt("ic2HotCoolant",102); });
        oldCore=level.getBlockEntity(center);
        ((Container)oldCore).setItem(0,new ItemStack(item("heat_vent")));
        anchorPort=level.getBlockEntity(port);
        var module=upgrade("fluid_ejector_upgrade",Direction.UP);
        ((Container)anchorPort).setItem(0,module);
        oldCore.setChanged();
        anchorPort.setChanged();
    }

    private void preserve() {
        check(loaded(edge) && loaded(edge-1),"missing boundary chunks");
        hatchItems=slots(level,hatch,58);
        chamberItems=slots(level,chamber,58);
        check(hatchItems.getItem(0).is(item("heat_vent")) && chamberItems.getItem(0).is(item("heat_vent")),
                "core inventory inaccessible");
        portView=api.lookup(level,port,Direction.WEST);
        chamberView=api.lookup(level,chamber,Direction.WEST);
        coreView=api.lookup(level,center,Direction.WEST);
        check(portView!=null && coreView!=null && chamberView!=null,"boundary tanks not exposed");
        level.setChunkForced(edge,BASE,false);
    }

    private void closed(H view,String where) {
        api.transaction(null,true,tx->{
            check(api.insert(view,fluid("ic2:coolant"),api.unit,tx)==0,"stale inlet "+where);
            check(api.extract(view,fluid("ic2:hot_coolant"),false,api.unit,tx)==0,"stale outlet "+where);
        });
    }

    private void unavailable(String reason) {
        discard(hatchItems,"hatch "+reason);
        discard(chamberItems,"chamber "+reason);
        closed(portView,"port "+reason);
        closed(chamberView,"chamber "+reason);
        closed(coreView,"core "+reason);
    }

    private void missing() {
        check(!loaded(edge) && loaded(edge-1),"only core chunk should unload "+edge);
        check(level.getBlockEntity(port)==anchorPort,"the port did not stay loaded");
        unavailable("unloaded core");
        check(HopperBlockEntity.getContainerAt(level,hatch)==null
                && HopperBlockEntity.getContainerAt(level,chamber)==null,"orphan inventory");
        check(api.lookup(level,port,Direction.WEST)==null && api.lookup(level,chamber,Direction.WEST)==null,
                "orphan tank");
        check(((FluidPort)anchorPort).fill("ic2:coolant",1,false)==0,"orphan direct fill");
        check(!loaded(edge),"an unloaded reactor was force-loaded by a query");
        level.setChunkForced(edge,BASE,true);
    }

    private boolean ready() {
        return switch (step) {
            case 1,4,6 -> loaded(edge) && loaded(edge-1) && level.shouldTickBlocksAt(center);
            case 3 -> !loaded(edge);
            case 5 -> !loaded(edge) && !loaded(edge-1) && oldCore.isRemoved() && anchorPort.isRemoved();
            default -> true;
        };
    }

    private void resume() {
        // The full-chunk edge can retain the old LevelChunk at a lower ticket status.
        // Resuming the very same block entity is legal. Replaced entities must stay invalid.
        var active=level.getBlockEntity(center);
        check(active!=null && level.getBlockEntity(port)==anchorPort,"anchor port replaced");
        if (active!=oldCore) unavailable("reactivated edge");
        var tag=active.saveCustomOnly(level.registryAccess());
        check(tag.getIntOr("ic2Coolant",-1)==777 && tag.getIntOr("ic2HotCoolant",-1)==102
                && ((Container)active).countItem(item("heat_vent"))==1,"partial unload changed amounts");
        oldCore=active;
        preserve();
        level.setChunkForced(BASE,BASE,false);
    }

    private void unloaded() {
        unavailable("fully unloaded");
        check(!loaded(edge) && !loaded(edge-1),"cached handles reloaded their chunks");
        level.setChunkForced(BASE,BASE,true);
        level.setChunkForced(edge,BASE,true);
    }

    private void restore() {
        check(loaded(edge) && level.getBlockEntity(center)!=oldCore && level.getBlockEntity(port)!=anchorPort,
                "full unload did not replace the core and port");
        unavailable("reloaded core");
        anchorPort=level.getBlockEntity(port);
        var tile=level.getBlockEntity(center);
        var saved=tile.saveCustomOnly(level.registryAccess());
        var component=item("heat_vent");
        check(saved.getIntOr("ic2Coolant",-1)==777 && saved.getIntOr("ic2HotCoolant",-1)==102
                && ((Container)tile).countItem(component)==1,"reloaded amounts "+saved);
        check(slots(level,hatch,58).getItem(0).is(component)
                && slots(level,chamber,58).getItem(0).is(component),"reloaded links");
        var fresh=api.lookup(level,port,Direction.WEST);
        var view=slots(level,hatch,58);
        var freshChamber=api.lookup(level,chamber,Direction.WEST);
        check(fresh!=null && freshChamber!=null,"reloaded tanks");
        var broken=center.north(2);
        level.setBlockAndUpdate(broken,Blocks.AIR.defaultBlockState());
        discard(view,"open shell");
        closed(fresh,"open shell");
        closed(freshChamber,"open shell");
        check(HopperBlockEntity.getContainerAt(level,hatch)==null
                && slots(level,chamber,58).getItem(0).is(component),"open-shell item access");
        check(((FluidPort)anchorPort).drain("ic2:hot_coolant",1,false)==0,"open-shell extraction");
        ((Container)anchorPort).removeItemNoUpdate(0);
        ((Container)tile).removeItemNoUpdate(0);
        for (var p:box()) level.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState());
        level.setChunkForced(edge,BASE,false);
    }

    private void electric(int period) {
        // The remote vessel has been removed. Reuse the earlier, empty hopper fixture in the main chunk.
        var core=new BlockPos(8,207,8);
        var left=core.west();
        var right=core.east();
        var chamber=block("reactor_chamber").defaultBlockState();
        var air=Blocks.AIR.defaultBlockState();
        var net=EnergyNet.instance;
        if (period==0) {
            for (var p:BlockPos.betweenClosed(core.west(2),core.east(2)))
                check(level.isEmptyBlock(p),"electric reactor fixture occupied at "+p);
            level.setBlockAndUpdate(core,block("nuclear_reactor").defaultBlockState());
            level.setBlockAndUpdate(left,chamber);
            for (var sink:List.of(core.west(2),core.east(2))) {
                level.setBlockAndUpdate(sink,block("macerator").defaultBlockState());
                update(level,sink,tag->tag.putInt("ic2Delay",0)); // Existing, already connected consumers.
            }
            // Resume after a saved fuel pass, without advancing the next 20-tick heat/fuel calculation.
            update(level,core,tag->{tag.putInt("ic2Phase",1); tag.putDouble("ic2Output",5.0);});
            return;
        }
        var owner=level.getBlockEntity(core);
        check(owner.saveCustomOnly(level.registryAccess()).getIntOr("ic2Phase",-1)==1+period*3,
                "unexpected reactor simulation phase");
        int received=0;
        for (var side:List.of(Direction.WEST,Direction.EAST)) {
            var pos=core.relative(side);
            var port=net.getSubTile(level,pos);
            if (level.getBlockState(pos).is(chamber.getBlock())) {
                check(port!=null && port.owner()==level.getBlockEntity(pos) && net.getTile(level,pos)==owner,
                        "wrong physical chamber or energy endpoint "+side);
            } else check(port==null,"stale energy endpoint "+side);
            var sink=level.getBlockEntity(pos.relative(side)).saveCustomOnly(level.registryAccess());
            int energy=sink.getIntOr("ic2Energy",-1);
            check(energy>=0 && (period>1 || energy==(side==Direction.WEST ? 15 : 0))
                    && (period!=2 || energy==15),"wrong energy recipient "+period+" "+side+": "+energy);
            received+=energy;
        }
        check(received==15*period,"shared chamber output after "+(3*period)+" ticks: "+received);
        switch (period) {
            case 1 -> {
                level.setBlockAndUpdate(left,air);
                level.setBlockAndUpdate(right,chamber);
                check(net.getSubTile(level,left)==null,"detached chamber retained its EU endpoint");
            }
            case 2 -> level.setBlockAndUpdate(left,chamber);
            case 3 -> {
                level.setBlockAndUpdate(right,air);
                level.setBlockAndUpdate(left,air);
                level.setBlockAndUpdate(left,chamber);
                check(net.getSubTile(level,left)==null,"same-position chamber inherited the previous endpoint");
            }
            case 4 -> {
                level.setBlockAndUpdate(core,air);
                check(net.getSubTile(level,left)==null,"chamber still connected to missing core");
                for (var p:BlockPos.betweenClosed(core.west(2),core.east(2))) level.setBlockAndUpdate(p,air);
            }
        }
    }

    private void advance() {
        int phase=step++;
        switch (phase) {
            case 0 -> prepare();
            case 1 -> build();
            case 2 -> preserve();
            case 3 -> missing();
            case 4 -> resume();
            case 5 -> unloaded();
            case 6 -> { restore(); electric(0); }
            case 7,8,9,10 -> electric(phase-6);
            default -> throw new AssertionError("duplicate reactor test phase");
        }
    }
}
