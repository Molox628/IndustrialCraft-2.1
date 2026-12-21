package ic2test.cells;

import ic2.api.transport.FluidPort;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.TagValueInput;

/** Exercise the installed mod through the loader transfer API and IC2's public FluidPort. */
abstract class TankProbe<H, T> {
    private static final Map<String, Integer> CAPACITIES = Map.of("tank",24000, "bronze_tank",32000,
            "iron_tank",32000, "steel_tank",128000, "iridium_tank",1024000);
    static final BlockPos POS = new BlockPos(3,211,3);
    private static final Component LABEL = Component.literal("Fluid transfer probe");
    static final DataComponentPatch PATCH = DataComponentPatch.builder().set(DataComponents.CUSTOM_NAME,LABEL).build();

    // A storage-only add-on fluid without a world block, bucket or IC2 recipe.
    static final Identifier SAMPLE_ID = Identifier.parse("ic2_cell_probe:sample");
    static final class SampleFluid extends net.minecraft.world.level.material.WaterFluid {
        SampleFluid() { super(Fluid.Properties.of()); }
        @Override public net.minecraft.world.level.block.state.BlockState createLegacyBlock(
                net.minecraft.world.level.material.FluidState state) { return Blocks.AIR.defaultBlockState(); }
    }

    // This independent native tank is attached only to the west face of the eastern dropper.
    static final BlockPos FOREIGN = POS.east();
    private static int reduceAt;
    static boolean externalOpen = true;
    private static int replaceAt;
    private static Runnable replaceForeign;

    static long allowance(long proposed) {
        if (replaceAt>0 && --replaceAt==0) replaceForeign.run();
        return reduceAt > 0 && --reduceAt == 0 ? Math.max(0,proposed-1) : proposed;
    }

    abstract void setup(Fluid type,int amountMb);
    final void setup(int amountMb) { setup(Fluids.WATER,amountMb); }
    abstract Fluid foreignFluid();
    abstract long foreignAmount();
    abstract long insertTagged(H to, Fluid fluid, long amount, T tx);

    record Reading(Fluid fluid, long amount, long capacity) {}

    final long unit;
    private final long limit;

    TankProbe(long bucket, long limit) {
        check(bucket > 0 && bucket % 1000 == 0, "bucket units");
        this.unit = bucket / 1000;
        this.limit = limit;
    }

    final H lookup(ServerLevel level, Direction side) { return lookup(level,POS,side); }
    abstract H lookup(ServerLevel level, BlockPos pos, Direction side);
    abstract Reading read(H handler);
    abstract void transaction(T parent, boolean commit, Consumer<T> action);
    abstract long extract(H from, Fluid fluid, boolean tagged, long amount, T tx);
    abstract long insert(H to, Fluid fluid, long amount, T tx);
    abstract long fillCell(SimpleContainer cell, Fluid fluid, long amount, T tx);

    static void check(boolean value, String message) {
        if (!value) throw new AssertionError("IC2 block fluid storage: " + message);
    }

    static Item item(String path) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("ic2",path)).orElseThrow();
    }

    private static void place(ServerLevel level, String block) {
        level.setBlockAndUpdate(POS,Blocks.AIR.defaultBlockState());
        var target=BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("ic2",block)).orElseThrow();
        level.setBlockAndUpdate(POS,target.defaultBlockState());
    }

    private static void contents(ServerLevel level,String fluid,int amount) {
        var tile=level.getBlockEntity(POS);
        var tag=tile.saveCustomOnly(level.registryAccess());
        tag.putString("ic2FluidId",fluid);
        tag.putInt("ic2Amount",amount);
        tile.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,level.registryAccess(),tag));
    }

    private static void saved(ServerLevel level,String fluid,int amount) {
        var tag=level.getBlockEntity(POS).saveCustomOnly(level.registryAccess());
        check(tag.getIntOr("ic2Amount",-1)==amount && tag.getStringOr("ic2FluidId","?").equals(fluid),
                "expected persisted "+amount+" mB "+fluid+", found "+tag);
    }

    private void expect(H handler,Fluid fluid,int amount,int capacity) {
        check(handler!=null,"missing provider");
        var result=read(handler);
        check(result.fluid==fluid && result.amount==amount*unit && result.capacity==capacity*unit,
                "expected "+fluid+" "+amount+"/"+capacity+" mB, found "+result);
    }

    static <E extends BlockEntity> void tick(ServerLevel level,BlockEntityType<E> type) {
        tick(level,POS,type);
    }
    static <E extends BlockEntity> void tick(ServerLevel level,BlockPos pos,BlockEntityType<E> type) {
        var state=level.getBlockState(pos);
        state.getTicker(level,type).tick(level,pos,state,type.getBlockEntity(level,pos));
    }

    private void slots(ServerLevel level) {
        var tile=level.getBlockEntity(POS);
        var inventory=(Container)tile;
        contents(level,"minecraft:water",1500);
        inventory.setItem(2,new ItemStack(item("fluid_cell")));
        var from=lookup(level,Direction.UP);
        transaction(null,false,tx->{
            check(extract(from,Fluids.WATER,false,300*unit,tx)==300*unit,"tank slot setup");
            tick(level,tile.getType());
            expect(from,Fluids.WATER,1200,32000);
            check(inventory.getItem(2).is(item("fluid_cell")) && inventory.getItem(3).isEmpty(),
                    "tank slot filled from an uncommitted extraction");
        });
        tick(level,tile.getType());
        expect(from,Fluids.WATER,500,32000);
        check(inventory.getItem(2).isEmpty() && inventory.removeItemNoUpdate(3).is(item("water_cell")),
                "tank slot did not resume after abort");
    }

    private void transactions(ServerLevel level,int capacity) {
        H first=lookup(level,Direction.UP), other=lookup(level,Direction.DOWN);
        var direct=(FluidPort)level.getBlockEntity(POS);
        expect(first,Fluids.EMPTY,0,capacity);
        transaction(null,false,outer->{
            check(insert(first,Fluids.WATER,unit-1,outer)==0,"fractional insertion");
            check(insertTagged(first,Fluids.WATER,unit,outer)==0,"tagged insertion");
            transaction(outer,true,child->check(insert(first,Fluids.WATER,limit,child)==capacity*unit,
                    "capacity limit on insertion"));
            expect(other,Fluids.WATER,capacity,capacity);
            check(direct.drain("minecraft:water",1,false)==0,"extraction of uncommitted deposit");
            saved(level,"",0);
        });
        expect(first,Fluids.EMPTY,0,capacity);
        transaction(null,true,outer->{
            check(insert(first,Fluids.WATER,1378*unit-1,outer)==1377*unit,"rounded insertion");
            check(insert(other,Fluids.LAVA,10*unit,outer)==0,"incompatible liquid");
            transaction(outer,false,child->{
                check(extract(other,Fluids.WATER,false,limit,child)==1377*unit,"empty inner tank");
                check(insert(first,Fluids.LAVA,38*unit,child)==38*unit,"inner fluid change");
                expect(other,Fluids.LAVA,38,capacity);
                saved(level,"",0);
            });
            expect(first,Fluids.WATER,1377,capacity);
            saved(level,"",0);
        });
        saved(level,"minecraft:water",1377);
        for (var side:Direction.values()) expect(lookup(level,side),Fluids.WATER,1377,capacity);
        expect(lookup(level,null),Fluids.WATER,1377,capacity);
        transaction(null,true,tx->{
            check(extract(first,Fluids.LAVA,false,unit,tx)==0,"wrong fluid accepted");
            check(extract(first,Fluids.WATER,true,unit,tx)==0,"fluid with components accepted");
            check(extract(first,Fluids.WATER,false,unit-1,tx)==0,"fractional mB");
            check(extract(first,Fluids.WATER,false,0,tx)==0,"zero amount");
        });
        saved(level,"minecraft:water",1377);

        // A committed child must roll back with its parent, even if no parent-level write occurred.
        transaction(null,false,outer->{
            transaction(outer,true,inner->check(extract(first,Fluids.WATER,false,limit,inner)==1377*unit,
                    "oversized request"));
            expect(other,Fluids.EMPTY,0,capacity);
            check(direct.fill("minecraft:lava",1,false)==0,"fluid swap in empty uncommitted tank");
            saved(level,"minecraft:water",1377);
        });
        saved(level,"minecraft:water",1377);
        check(direct.drain("minecraft:water",1377,true)==1377,"direct port still locked after abort");
        transaction(null,true,outer->{
            check(extract(first,Fluids.WATER,false,101*unit-1,outer)==100*unit,"rounding down");
            expect(other,Fluids.WATER,1277,capacity);
            for (var simulate:new boolean[]{true,false}) {
                check(direct.fill("minecraft:water",1,simulate)==0,"reentrant direct fill");
                check(direct.drain("minecraft:water",1,simulate)==0,"reentrant direct drain");
            }
            transaction(outer,false,inner->{
                check(extract(other,Fluids.WATER,false,1000*unit,inner)==1000*unit,"nested transfer");
                transaction(inner,true,leaf->check(extract(first,Fluids.WATER,false,limit,leaf)==277*unit,
                        "nested remainder"));
                expect(first,Fluids.EMPTY,0,capacity);
                saved(level,"minecraft:water",1377);
            });
            expect(first,Fluids.WATER,1277,capacity);
            check(direct.drain("minecraft:water",1,false)==0,"nested rollback released root lock");
            transaction(outer,true,inner->check(extract(other,Fluids.WATER,false,576*unit,inner)==576*unit,
                    "second face"));
            saved(level,"minecraft:water",1377);
        });
        expect(first,Fluids.WATER,701,capacity);
        saved(level,"minecraft:water",701);
        check(direct.drain("minecraft:water",1000,false)==701,"direct drain locked after commit");
        check(direct.fill("minecraft:lava",capacity,false)==capacity,"direct refill after commit");
        expect(other,Fluids.LAVA,capacity,capacity);
        transaction(null,true,tx->check(extract(first,Fluids.LAVA,false,limit,tx)==capacity*unit,"capacity"));
        expect(other,Fluids.EMPTY,0,capacity);
        saved(level,"",0);
    }

    private void cells(ServerLevel level) {
        var label=new ItemStack(item("fluid_cell"));
        label.set(DataComponents.CUSTOM_NAME,LABEL);
        var cell=new SimpleContainer(label);
        var coolant=BuiltInRegistries.FLUID.getOptional(Identifier.parse("ic2:coolant")).orElseThrow();
        H from=lookup(level,Direction.NORTH);
        contents(level,"ic2:coolant",1377);
        for (boolean success:new boolean[]{false,true}) {
            transaction(null,success,outer->transaction(outer,true,inner->{
                long amount=extract(from,coolant,false,1000*unit,inner);
                check(amount==1000*unit && fillCell(cell,coolant,amount,inner)==amount,"tank to cell");
            }));
            var held=cell.getItem(0);
            check(held.is(item(success?"coolant_cell":"fluid_cell")) && held.getCount()==1
                    && LABEL.equals(held.get(DataComponents.CUSTOM_NAME)),"cell rollback or metadata");
            saved(level,"ic2:coolant",success?377:1377);
        }
    }

    private static void sideMask(ServerLevel level, boolean closed) {
        var tile = level.getBlockEntity(POS);
        var tag = tile.saveCustomOnly(level.registryAccess());
        tag.putInt("ic2BlockedFaces",closed ? 1 << Direction.EAST.get3DDataValue() : 0);
        tile.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,level.registryAccess(),tag));
        tick(level,tile.getType());
    }

    static ItemStack upgrade(String type, Direction face) {
        ItemStack item = new ItemStack(item(type));
        net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA,item,
                tag -> tag.putInt("dir",face.get3DDataValue()+1));
        return item;
    }

    private void pipes(ServerLevel level) {
        check(level.isEmptyBlock(FOREIGN) && level.isEmptyBlock(POS.west()),"occupied pipe test position");
        try {
            level.setBlockAndUpdate(FOREIGN,Blocks.DROPPER.defaultBlockState());
            level.setBlockAndUpdate(POS.west(),Blocks.DROPPER.defaultBlockState());
            for (var metal:new String[]{"bronze","steel"}) {
                for (var size:Map.of("tiny",400,"small",800,"medium",2400,"large",4800).entrySet()) {
                    setup(149);
                    String name = metal+"_pipe_"+size.getKey();
                    int capacity = size.getValue() * (metal.equals("steel") ? 2 : 1);
                    place(level,name);
                    var pipe=level.getBlockEntity(POS);
                    tick(level,pipe.getType());
                    check(level.getBlockState(POS).getValue(net.minecraft.world.level.block.PipeBlock.EAST)
                            && !level.getBlockState(POS).getValue(net.minecraft.world.level.block.PipeBlock.WEST),
                            "foreign sided connection "+name);
                    check(lookup(level,null)==null && lookup(level,Direction.WEST)==null,"unconnected face "+name);
                    H face=lookup(level,Direction.EAST);
                    expect(face,Fluids.EMPTY,0,capacity);
                    check(foreignAmount()==149,"passive intake "+name);
                    transaction(null,false,tx->{
                        check(insert(face,Fluids.WATER,limit,tx)==capacity*unit,"pipe capacity "+name);
                        tick(level,pipe.getType());
                        expect(face,Fluids.WATER,capacity,capacity);
                        saved(level,"",0);
                    });
                    check(foreignAmount()==149,"pending pipe sent fluid "+name);
                    transaction(null,true,tx->check(insert(face,Fluids.WATER,limit,tx)==capacity*unit,"fill "+name));
                    tick(level,pipe.getType());
                    expect(face,Fluids.WATER,capacity-capacity/20,capacity);
                    check(foreignAmount()==149+capacity/20,"outlet rate "+name+" = "+foreignAmount());
                }
            }

            setup(149);
            place(level,"bronze_pipe_medium");
            var pipe=level.getBlockEntity(POS);
            var items=(Container)pipe;
            tick(level,pipe.getType());
            H face=lookup(level,Direction.EAST);
            externalOpen=false;
            for (int i=0;i<20;i++) tick(level,pipe.getType());
            check(lookup(level,Direction.EAST)==null,"pipe retained an unavailable provider");
            transaction(null,true,tx->check(insert(face,Fluids.WATER,unit,tx)==0,"cached pipe provider"));
            externalOpen=true;
            for (int i=0;i<20;i++) tick(level,pipe.getType());
            check(lookup(level,Direction.EAST)!=null,"pipe did not discover a new provider");
            items.setItem(Direction.EAST.ordinal(),new ItemStack(item("pump_lv_cover")));
            items.setChanged();
            // The second call shrinks its offer after simulation. Both inventories must be unchanged.
            reduceAt=2;
            tick(level,pipe.getType());
            check(reduceAt==0 && foreignAmount()==149,"rollback of a reduced withdrawal");
            saved(level,"",0);
            tick(level,pipe.getType());
            expect(face,Fluids.WATER,32,2400);
            check(foreignAmount()==117,"LV cover");
            transaction(null,true,tx->{
                check(extract(face,Fluids.WATER,false,32*unit,tx)==0,"cached view bypassed cover");
                check(insert(face,Fluids.WATER,unit,tx)==unit,"input blocked by cover");
            });
            sideMask(level,true);
            check(lookup(level,Direction.EAST)==null,"closed pipe lookup");
            transaction(null,true,tx->check(insert(face,Fluids.WATER,unit,tx)==0,"cached view bypassed wrench"));
            check(foreignAmount()==117,"blocked cover pumped");
            items.setItem(Direction.EAST.ordinal(),new ItemStack(item("pump_mv_cover")));
            items.setChanged();
            sideMask(level,false);
            expect(lookup(level,Direction.EAST),Fluids.WATER,150,2400);
            check(foreignAmount()==0,"MV cover left or rounded droplets");
            items.removeItemNoUpdate(Direction.EAST.ordinal());
            items.setChanged();

            setup(107);
            place(level,"tank");
            var machine=level.getBlockEntity(POS);
            var inventory=(Container)machine;
            inventory.setItem(4,upgrade("fluid_pulling_upgrade",Direction.WEST));
            tick(level,machine.getType());
            saved(level,"",0);
            inventory.setItem(4,upgrade("fluid_pulling_upgrade",Direction.EAST));
            replaceForeign=()->{
                var previous=level.getBlockEntity(FOREIGN);
                level.setBlockAndUpdate(FOREIGN,Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(FOREIGN,Blocks.DROPPER.defaultBlockState());
                check(previous!=level.getBlockEntity(FOREIGN),"foreign fixture replacement");
            };
            // The capability object is intentionally reused by the replacement dropper.
            for (int invocation=1;invocation<=2;invocation++) {
                replaceAt=invocation;
                tick(level,machine.getType());
                check(replaceAt==0 && foreignAmount()==107,"withdrawal followed foreign replacement");
                saved(level,"",0);
            }
            tick(level,machine.getType());
            saved(level,"minecraft:water",50);
            check(foreignAmount()==57,"directed pulling upgrade");
            inventory.setItem(4,upgrade("fluid_ejector_upgrade",Direction.EAST));
            replaceAt=2;
            tick(level,machine.getType());
            check(replaceAt==0 && foreignAmount()==57,"deposit followed foreign replacement");
            saved(level,"minecraft:water",50);
            reduceAt=2;
            tick(level,machine.getType());
            check(reduceAt==0 && foreignAmount()==57,"rollback of a reduced deposit");
            saved(level,"minecraft:water",50);
            tick(level,machine.getType());
            check(foreignAmount()==107,"directed ejector upgrade");
            saved(level,"",0);
            inventory.removeItemNoUpdate(4);
            automation(level);
            roundTrip(level);
            thermal(level);
            machines(level);
            production(level);
            vessel(level);
        } finally {
            reduceAt=0;
            externalOpen=true;
            replaceAt=0;
            replaceForeign=null;
            level.setBlockAndUpdate(FOREIGN,Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(POS.west(),Blocks.AIR.defaultBlockState());
        }
    }

    static Fluid fluid(String id) {
        return BuiltInRegistries.FLUID.getOptional(Identifier.parse(id)).orElseThrow();
    }

    static net.minecraft.world.level.block.Block block(String id) {
        return BuiltInRegistries.BLOCK.getOptional(Identifier.parse("ic2:"+id)).orElseThrow();
    }

    static void update(ServerLevel level,BlockPos pos,Consumer<net.minecraft.nbt.CompoundTag> change) {
        var tile=level.getBlockEntity(pos);
        var tag=tile.saveCustomOnly(level.registryAccess());
        change.accept(tag);
        tile.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,level.registryAccess(),tag));
    }

    /** Foreign variant through each routed output, with input permissions and an aborted metered tick. */
    private void automation(ServerLevel level) {
        var sample=fluid(SAMPLE_ID.toString());
        for (String id:new String[]{"fluid_distributor","weighted_fluid_distributor","fluid_regulator"}) {
            boolean regulated=id.equals("fluid_regulator");
            setup(sample,113);
            place(level,id);
            if (regulated) level.setBlockAndUpdate(POS,level.getBlockState(POS).setValue(
                    net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING,Direction.EAST));
            update(level,POS,tag->{
                if (id.startsWith("weighted")) tag.putIntArray("ic2Priority",new int[]{5});
                if (regulated) {
                    tag.putInt("ic2Energy",20);
                    tag.putInt("ic2Rate",71);
                    tag.putBoolean("ic2Mode",true);
                }
            });
            H input=lookup(level,Direction.NORTH);
            check(input!=null && lookup(level,Direction.EAST)==null && lookup(level,null)==null,
                    "wrong input faces on "+id);
            var tile=level.getBlockEntity(POS);
            transaction(null,false,tx->{
                check(insert(input,sample,101*unit,tx)==101*unit,"routed insertion "+id);
                check(extract(input,sample,false,unit,tx)==0,"routed extraction bypass "+id);
                tick(level,tile.getType());
                check(foreignAmount()==113,"uncommitted output on "+id);
                saved(level,"",0);
            });
            transaction(null,true,tx->check(insert(input,sample,101*unit,tx)==101*unit,"routed commit "+id));
            if (regulated) {
                reduceAt=2;
                tick(level,tile.getType());
                check(reduceAt==0 && foreignAmount()==113 && tile.saveCustomOnly(level.registryAccess())
                        .getIntOr("ic2Energy",-1)==20,"regulator spent EU on rejected transfer");
                saved(level,SAMPLE_ID.toString(),101);
            }
            tick(level,tile.getType());
            check(foreignFluid()==sample && foreignAmount()==(regulated ? 184 : 214),"external output "+id);
            saved(level,regulated ? SAMPLE_ID.toString() : "",regulated ? 30 : 0);
            if (regulated) check(tile.saveCustomOnly(level.registryAccess()).getIntOr("ic2Energy",-1)==10,
                    "regulator cost");
            if (id.equals("fluid_distributor")) {
                update(level,POS,tag->tag.putBoolean("ic2Mode",true));
                check(lookup(level,Direction.EAST)!=null && lookup(level,Direction.NORTH)==null,
                        "distributor mode did not flip input faces");
                transaction(null,true,tx->check(insert(input,sample,unit,tx)==0,"cached distributor view"));
            }
        }
    }

    private void roundTrip(ServerLevel level) {
        var sample=fluid(SAMPLE_ID.toString());
        setup(sample,1407);
        level.setBlockAndUpdate(POS.west(),block("iron_tank").defaultBlockState());
        place(level,"bronze_pipe_medium");
        var pipe=level.getBlockEntity(POS);
        var slots=(Container)pipe;
        for (Direction inlet:new Direction[]{Direction.EAST,Direction.WEST}) {
            slots.setItem(inlet.ordinal(),new ItemStack(item("pump_lv_cover")));
            slots.setChanged();
            for(int i=0;i<44;i++) {
                if (i==17) update(level,POS,tag->{});
                tick(level,pipe.getType());
            }
            int expected=inlet==Direction.EAST ? 1407 : 0;
            var saved=level.getBlockEntity(POS.west()).saveCustomOnly(level.registryAccess());
            check(saved.getIntOr("ic2Amount",-1)==expected && (expected==0
                    ||saved.getStringOr("ic2FluidId","").equals(SAMPLE_ID.toString())),"metal tank round trip "+saved);
            check(foreignAmount()==1407-expected,"foreign tank round trip "+inlet);
            saved(level,"",0);
            slots.removeItemNoUpdate(inlet.ordinal());
            slots.setChanged();
        }
        check(foreignFluid()==sample,"foreign liquid changed on round trip");
    }

    /** The pump, geothermal and Stirling persist different fields, never speculative amounts. */
    private void machines(ServerLevel level) {
        var sample=fluid(SAMPLE_ID.toString());
        place(level,"pump");
        update(level,POS,tag->{
            tag.putString("ic2Fluid",SAMPLE_ID.toString());
            tag.putInt("ic2Amount",377);
        });
        var pump=level.getBlockEntity(POS);
        H outlet=lookup(level,Direction.DOWN);
        expect(outlet,sample,377,8000);
        check(lookup(level,null)==null,"unsided pump");
        transaction(null,false,tx->{
            check(insert(outlet,sample,unit,tx)==0,"insertion into pump");
            check(extract(outlet,sample,false,137*unit,tx)==137*unit,"pump extract");
            check(((FluidPort)pump).drain(SAMPLE_ID.toString(),1,false)==0,"pump withdrew reserved fluid");
            check(pump.saveCustomOnly(level.registryAccess()).getIntOr("ic2Amount",-1)==377,"saved tentative pump");
            expect(outlet,sample,240,8000);
        });
        expect(outlet,sample,377,8000);
        transaction(null,true,tx->check(extract(outlet,sample,false,limit,tx)==377*unit,"pump output"));
        update(level,POS,tag->{});
        expect(outlet,Fluids.EMPTY,0,8000);

        place(level,"geo_generator");
        var geo=level.getBlockEntity(POS);
        H lava=lookup(level,Direction.EAST);
        check(lava!=null && lookup(level,null)==null,"geothermal connections");
        transaction(null,true,tx->{
            check(insert(lava,Fluids.WATER,unit,tx)==0 && insert(lava,sample,unit,tx)==0,"foreign geothermal fuel");
            check(insert(lava,Fluids.LAVA,limit,tx)==8000*unit,"geothermal capacity");
            check(extract(lava,Fluids.LAVA,false,unit,tx)==0,"withdrew geothermal fuel");
            tick(level,geo.getType());
            check(geo.saveCustomOnly(level.registryAccess()).getIntOr("ic2Fluid",-1)==0,"tentative lava");
        });
        update(level,POS,tag->{});
        expect(lava,Fluids.LAVA,8000,8000);

        place(level,"stirling_kinetic_generator");
        var hot=fluid("ic2:hot_water");
        var old=fluid("ic2:hot_coolant");
        var stirling=level.getBlockEntity(POS);
        H pair=lookup(level,Direction.WEST);
        check(pair!=null && lookup(level,null)==null,"Stirling connections");
        update(level,POS,tag->{ tag.putInt("ic2Output",113); tag.putBoolean("ic2StirlingWater",true); });
        for (boolean commit:new boolean[]{false,true}) {
            transaction(null,commit,tx->{
                check(insert(pair,hot,unit,tx)==0,"Stirling accepted hot water");
                check(insert(pair,Fluids.WATER,limit,tx)==2000*unit,"Stirling input");
                check(extract(pair,Fluids.WATER,false,unit,tx)==0,"Stirling input theft");
                check(extract(pair,hot,false,53*unit,tx)==53*unit,"Stirling output");
                check(((FluidPort)stirling).drain("ic2:hot_water",1,false)==0,"Stirling direct extraction");
                tick(level,stirling.getType());
                var tag=stirling.saveCustomOnly(level.registryAccess());
                check(tag.getIntOr("ic2Fluid",-1)==0 && tag.getIntOr("ic2Output",-1)==113,"tentative Stirling");
            });
            update(level,POS,tag->check(tag.getIntOr("ic2Fluid",-1)==(commit?2000:0)
                    && tag.getIntOr("ic2Output",-1)==(commit?60:113),"Stirling mixed transfer "+commit));
        }
        update(level,POS,tag->{
            tag.putInt("ic2Fluid",0);
            tag.putInt("ic2Output",29);
            tag.putBoolean("ic2StirlingWater",false);
        });
        transaction(null,true,tx->{
            check(insert(pair,Fluids.WATER,unit,tx)==0 && extract(pair,hot,false,unit,tx)==0,"converted legacy coolant");
            check(extract(pair,old,false,limit,tx)==29*unit,"legacy Stirling output");
        });
        tick(level,stirling.getType());
        transaction(null,true,tx->check(insert(pair,Fluids.WATER,31*unit,tx)==31*unit,"Stirling after migration"));
    }

    /** Recipe machines, dual tanks, and the output-only face of a coke kiln. */
    private void production(ServerLevel level) {
        record Feed(String block, Fluid entry, int capacity, String field) {}
        var uu=fluid("ic2:uu_matter");
        for (var test:new Feed[]{
                new Feed("ore_washing_plant",Fluids.WATER,8000,"ic2Water"),
                new Feed("blast_furnace",fluid("ic2:air"),8000,"ic2Water"),
                new Feed("electrolyzer",Fluids.WATER,8000,"ic2Water")}) {
            place(level,test.block);
            var tile=level.getBlockEntity(POS);
            H face=lookup(level,Direction.SOUTH);
            check(face!=null && lookup(level,null)==null,"connections "+test.block);
            for (boolean commit:new boolean[]{false,true}) {
                transaction(null,commit,tx->{
                    check(insert(face,Fluids.LAVA,unit,tx)==0,"unexpected fuel "+test.block);
                    check(insert(face,test.entry,limit,tx)==test.capacity*unit,"input "+test.block);
                    check(extract(face,test.entry,false,unit,tx)==0,"drained "+test.block);
                    check(((FluidPort)tile).fill(BuiltInRegistries.FLUID.getKey(test.entry).toString(),1,false)==0,
                            "concurrent fill "+test.block);
                    tick(level,tile.getType());
                    check(tile.saveCustomOnly(level.registryAccess()).getIntOr(test.field,0)==0,"speculative "+test.block);
                });
                update(level,POS,tag->check(tag.getIntOr(test.field,0)==(commit?test.capacity:0),"saved "+test.block));
                expect(face,commit?test.entry:Fluids.EMPTY,commit?test.capacity:0,test.capacity);
            }
        }

        // TileEntityMatter and TileEntityReplicator both use addTank(...,predicate), i.e. Access.IO.
        for (String id:new String[]{"matter_generator","replicator"}) {
            int capacity=id.equals("matter_generator")?8000:16000;
            place(level,id);
            update(level,POS,tag->tag.putInt("tank",391));
            H matter=lookup(level,Direction.WEST);
            expect(matter,uu,391,capacity);
            var local=(FluidPort)level.getBlockEntity(POS);
            transaction(null,true,tx->{
                check(insert(matter,Fluids.WATER,unit,tx)==0,"mixed matter "+id);
                check(insert(matter,uu,limit,tx)==(capacity-391)*unit,"matter capacity "+id);
                check(extract(matter,uu,false,651*unit,tx)==651*unit,"matter output "+id);
                check(local.drain("ic2:uu_matter",1,false)==0 && local.fill("ic2:uu_matter",1,false)==0,
                        "concurrent matter transfer "+id);
            });
            update(level,POS,tag->{});
            expect(matter,uu,capacity-651,capacity);
            check(local.drain("ic2:uu_matter",19,false)==19 && local.fill("ic2:uu_matter",670,false)==670,
                    "internal and native permissions differ "+id);
            expect(matter,uu,capacity,capacity);
        }

        place(level,"fluid_bottler");
        H bottler=lookup(level,Direction.UP);
        var gas=fluid("ic2:biogas");
        transaction(null,true,tx->{
            check(insert(bottler,gas,131*unit,tx)==131*unit,"bottler fill");
            check(extract(bottler,gas,false,11*unit,tx)==11*unit,"bottler drain");
        });
        update(level,POS,tag->{});
        expect(bottler,gas,120,8000);
        var sample=fluid(SAMPLE_ID.toString());
        transaction(null,true,tx->{
            check(extract(bottler,gas,false,limit,tx)==120*unit,"bottler second drain");
            check(insert(bottler,sample,87*unit,tx)==87*unit,"foreign bottler input");
        });
        update(level,POS,tag->{});
        expect(bottler,sample,87,8000);

        place(level,"cropmatron");
        H farm=lookup(level,Direction.DOWN);
        var weedEx=fluid("ic2:weed_ex");
        transaction(null,true,tx->{
            check(insert(farm,weedEx,limit,tx)==2000*unit,"herbicide tank");
            check(insert(farm,Fluids.WATER,limit,tx)==2000*unit,"water tank");
            check(extract(farm,weedEx,false,unit,tx)==0 && extract(farm,Fluids.WATER,false,unit,tx)==0,
                    "drained farm inputs");
        });
        update(level,POS,tag->check(tag.getIntOr("water",0)==2000 && tag.getIntOr("weedEx",0)==2000,
                "independent cropmatron tanks"));

        record Pair(String block,String inField,String outField,String productField,Fluid input,Fluid product,int capacity) {}
        for (Pair test:new Pair[]{
                new Pair("canner","ic2InputAmount","ic2OutputAmount","ic2OutputFluid",fluid(SAMPLE_ID.toString()),gas,8000),
                new Pair("liquid_heat_exchanger","ic2HotCoolant","ic2Coolant","ic2ColdFluid",
                        Fluids.LAVA,fluid("ic2:pahoehoe_lava"),2000)}) {
            place(level,test.block);
            update(level,POS,tag->{
                tag.putString(test.productField,BuiltInRegistries.FLUID.getKey(test.product).toString());
                tag.putInt(test.outField,257);
            });
            H pair=lookup(level,Direction.NORTH);
            check(pair!=null && lookup(level,null)==null,"dual ports "+test.block);
            for (boolean commit:new boolean[]{false,true}) {
                transaction(null,commit,tx->{
                    check(insert(pair,test.input,limit,tx)==test.capacity*unit,"input capacity "+test.block);
                    check(extract(pair,test.input,false,unit,tx)==0,"extracted input "+test.block);
                    check(insert(pair,test.product,unit,tx)==0,"filled output "+test.block);
                    check(extract(pair,test.product,false,125*unit,tx)==125*unit,"output amount "+test.block);
                });
                update(level,POS,tag->check(tag.getIntOr(test.inField,0)==(commit?test.capacity:0)
                        && tag.getIntOr(test.outField,0)==(commit?132:257),"saved dual ports "+test.block));
            }
        }

        place(level,"coke_kiln_grate");
        var facing=net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
        level.setBlockAndUpdate(POS,level.getBlockState(POS).setValue(facing,Direction.SOUTH));
        update(level,POS,tag->tag.putInt("ic2Amount",707));
        var creosote=fluid("ic2:creosote");
        H grate=lookup(level,Direction.SOUTH);
        expect(grate,creosote,707,64000);
        for (var side:Direction.values()) if (side!=Direction.SOUTH)
            check(lookup(level,side)==null,"grate face "+side);
        level.setBlockAndUpdate(POS,level.getBlockState(POS).setValue(facing,Direction.DOWN));
        H bottom=lookup(level,Direction.DOWN);
        transaction(null,true,tx->{
            check(extract(grate,creosote,false,limit,tx)==0,"cached grate face after rotation");
            check(insert(bottom,creosote,unit,tx)==0,"inserted creosote via grate");
            check(extract(bottom,creosote,false,limit,tx)==707*unit,"drain rotated grate");
        });
        expect(bottom,Fluids.EMPTY,0,64000);
    }

    private static void portMenu(ServerLevel level, BlockPos pos) {
        var player=new net.minecraft.world.entity.player.Player(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"IC2PortTest")) {
            @Override public net.minecraft.world.level.GameType gameMode() {
                return net.minecraft.world.level.GameType.SURVIVAL;
            }
        };
        player.setPos(pos.getX()-1.5,pos.getY(),pos.getZ()+0.5);
        update(level,pos,tag->tag.remove("Items")); // Port-only chunks from 26.4.9.
        var tile=level.getBlockEntity(pos);
        var inventory=(net.minecraft.world.WorldlyContainer)tile;
        check(inventory.getContainerSize()==1 && inventory.isEmpty(),"old reactor port inventory");
        var menu=((net.minecraft.world.MenuProvider)tile).createMenu(1,player.getInventory(),player);
        check(menu!=null && menu.slots.size()==37 && menu.stillValid(player),"reactor port menu");
        player.containerMenu=menu;
        var slot=menu.getSlot(0);
        var ejector=upgrade("fluid_ejector_upgrade",Direction.WEST);
        var puller=upgrade("fluid_pulling_upgrade",Direction.EAST);
        var ordinary=upgrade("ejector_upgrade",Direction.WEST);
        check(slot.container==inventory && slot.x==80 && slot.y==43 && slot.getMaxStackSize()==64,
                "reactor fluid slot");
        check(slot.mayPlace(ejector) && slot.mayPlace(puller) && !slot.mayPlace(ordinary)
                && !slot.mayPlace(new ItemStack(item("overclocker_upgrade"))),"reactor port filter");
        for (Direction side:Direction.values()) {
            check(inventory.getSlotsForFace(side).length==0
                    && !inventory.canPlaceItemThroughFace(0,ejector,side)
                    && !inventory.canTakeItemThroughFace(0,ejector,side),"port upgrade automation "+side);
        }
        for (int i=0;i<36;i++) {
            var cell=menu.getSlot(i+1);
            check(cell.container==player.getInventory() && cell.x==8+18*(i%9) && cell.y==84+18*(i/9)+(i>=27?4:0),
                    "reactor port player slot "+i);
        }
        var source=menu.getSlot(1);
        source.set(ordinary);
        check(menu.quickMoveStack(player,1).isEmpty() && slot.getItem().isEmpty(),"shift-click invalid upgrade");
        source.set(ejector.copyWithCount(2));
        check(!menu.quickMoveStack(player,1).isEmpty() && source.getItem().isEmpty()
                && slot.getItem().getCount()==2,"shift-click port upgrade");
        update(level,pos,tag->{});
        check(slot.getItem().getCount()==2 && ItemStack.isSameItemSameComponents(slot.getItem(),ejector),
                "saved port upgrade direction");
        tick(level,pos,tile.getType()); // A port without a core never consumes upgrades.
        check(!menu.quickMoveStack(player,0).isEmpty() && inventory.isEmpty()
                && player.getInventory().countItem(ejector.getItem())==2,"port upgrade return");
        menu.removed(player);
        player.containerMenu=player.inventoryMenu;
    }

    private static void portTransfer(ServerLevel level, BlockPos center, BlockPos west, BlockPos east) {
        BlockPos supply=east.east(), destination=west.west();
        check(level.isEmptyBlock(supply) && level.isEmptyBlock(destination),"occupied port test");
        var source=level.getBlockEntity(east);
        var outlet=level.getBlockEntity(west);
        var pulling=(Container)source;
        var ejecting=(Container)outlet;
        try {
            level.setBlockAndUpdate(supply,block("tank").defaultBlockState());
            level.setBlockAndUpdate(destination,block("tank").defaultBlockState());
            var cold=(FluidPort)level.getBlockEntity(supply);
            var hot=(FluidPort)level.getBlockEntity(destination);
            check(cold.fill("ic2:coolant",213,false)==213,"port source");
            pulling.setItem(0,upgrade("fluid_pulling_upgrade",Direction.WEST));
            ejecting.setItem(0,upgrade("fluid_ejector_upgrade",Direction.EAST));
            tick(level,east,source.getType());
            tick(level,west,outlet.getType());
            check(cold.drain("ic2:coolant",1000,true)==213 && hot.fluidId().isEmpty(),"ignored port direction");
            pulling.setItem(0,upgrade("fluid_pulling_upgrade",Direction.EAST).copyWithCount(2));
            ejecting.setItem(0,upgrade("fluid_ejector_upgrade",Direction.WEST));
            update(level,east,tag->{});
            update(level,west,tag->{});
            tick(level,east,source.getType());
            tick(level,west,outlet.getType());
            check(cold.drain("ic2:coolant",1000,true)==13 && hot.drain("ic2:hot_coolant",1000,true)==50,
                    "port rate and direction");
            update(level,center,tag->{
                check(tag.getIntOr("ic2Coolant",-1)==9600 && tag.getIntOr("ic2HotCoolant",-1)==550,
                        "port coolant accounting");
                tag.putInt("ic2Coolant",9400);
                tag.putInt("ic2HotCoolant",600);
            });
        } finally {
            pulling.removeItemNoUpdate(0);
            ejecting.removeItemNoUpdate(0);
            level.setBlockAndUpdate(supply,Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(destination,Blocks.AIR.defaultBlockState());
        }
    }

    /** All access ports share the pair of reservoirs on a single, live 5x5x5 reactor. */
    private void vessel(ServerLevel level) {
        var center=new BlockPos(8,207,8);
        var west=center.west(2);
        var east=center.east(2);
        var box=BlockPos.betweenClosedStream(center.offset(-2,-2,-2),center.offset(2,2,2))
                .map(BlockPos::immutable).toList();
        for (var p:box) check(level.isEmptyBlock(p),"reactor fixture occupied at "+p);
        try {
            var port=block("reactor_fluid_port").defaultBlockState();
            var vessel=block("reactor_vessel").defaultBlockState();
            var core=block("nuclear_reactor").defaultBlockState();
            var chamber=block("reactor_chamber").defaultBlockState();
            level.setBlockAndUpdate(center,core);
            for (Direction side:Direction.values()) level.setBlockAndUpdate(center.relative(side),chamber);
            for (var p:box) if (p.distChessboard(center)==2) level.setBlockAndUpdate(p,vessel);
            level.setBlockAndUpdate(west,port);
            level.setBlockAndUpdate(east,port);
            check(lookup(level,west,Direction.WEST)==null,"unformed reactor port");
            portMenu(level,west);
            update(level,center,tag->{ tag.putInt("ic2Coolant",9400); tag.putInt("ic2HotCoolant",600); });
            var reactor=level.getBlockEntity(center);
            tick(level,center,reactor.getType());
            ReactorLinkProbe.hoppers(level,center);
            portTransfer(level,center,west,east);
            H left=lookup(level,west,Direction.WEST);
            H right=lookup(level,east,Direction.EAST);
            H middle=lookup(level,center,Direction.UP);
            H rear=lookup(level,center.north(),Direction.NORTH);
            check(left!=null && right!=null && middle!=null && rear!=null
                    && lookup(level,west,null)==null,"reactor port discovery");
            var cold=fluid("ic2:coolant");
            var hot=fluid("ic2:hot_coolant");
            for (boolean commit:new boolean[]{false,true}) {
                transaction(null,commit,outer->{
                    check(insert(left,cold,219*unit,outer)==219*unit,"reactor coolant input");
                    check(extract(right,hot,false,354*unit,outer)==354*unit,"reactor hot output");
                    check(((FluidPort)level.getBlockEntity(east)).fill("ic2:coolant",1,false)==0,
                            "reactor exposed tentative input");
                    check(((FluidPort)level.getBlockEntity(west)).drain("ic2:hot_coolant",1,false)==0,
                            "reactor exposed tentative output");
                    transaction(outer,false,child->{
                        check(insert(middle,cold,limit,child)==381*unit,"nested shared capacity");
                        check(extract(rear,hot,false,limit,child)==246*unit,"nested shared balance");
                    });
                    check(insert(right,cold,limit,outer)==381*unit,"reactor second port input");
                    check(extract(left,hot,false,limit,outer)==246*unit,"reactor second port output");
                    check(extract(right,hot,false,limit,outer)==0 && insert(left,cold,limit,outer)==0
                            && extract(middle,hot,false,limit,outer)==0 && insert(rear,cold,limit,outer)==0,
                            "reactor ports duplicated coolant");
                    var saved=reactor.saveCustomOnly(level.registryAccess());
                    check(saved.getIntOr("ic2Coolant",0)==9400 && saved.getIntOr("ic2HotCoolant",0)==600,
                            "speculative reactor save");
                });
                var saved=reactor.saveCustomOnly(level.registryAccess());
                check(saved.getIntOr("ic2Coolant",-1)==(commit?10000:9400)
                        && saved.getIntOr("ic2HotCoolant",-1)==(commit?0:600),"reactor commit "+commit);
            }
            update(level,center,tag->{
                tag.putInt("ic2Coolant",0);
                tag.putInt("ic2HotCoolant",45);
                tag.putBoolean("ic2HotWaterOutlet",true);
            });
            var water=fluid("ic2:hot_water");
            level.setBlockAndUpdate(west,vessel);
            level.setBlockAndUpdate(west,port);
            transaction(null,true,tx->{
                check(extract(left,water,false,limit,tx)==0 && insert(left,cold,limit,tx)==0,
                        "old port followed a replacement");
                check(extract(right,water,false,limit,tx)==45*unit,"remaining port disabled");
                check(insert(right,Fluids.WATER,109*unit,tx)==109*unit,"reactor water input");
                check(insert(right,cold,unit,tx)==0,"reactor mixed coolants");
            });
            level.setBlockAndUpdate(center,Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(center,core);
            tick(level,center,level.getBlockEntity(center).getType());
            H replacement=lookup(level,east,Direction.EAST);
            transaction(null,true,tx->{
                check(insert(right,cold,unit,tx)==0,"cached port followed replacement reactor");
                check(replacement!=null && insert(replacement,cold,unit,tx)==unit,"replacement reactor unreachable");
            });
        } finally {
            for (var p:box) level.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState());
        }
        ReactorLinkProbe.removal(level,center);
    }

    private void thermal(ServerLevel level) {
        var gas=fluid("ic2:biogas");
        var steam=fluid("ic2:steam");
        var biomass=fluid("ic2:biomass");
        var distilled=fluid("ic2:distilled_water");
        var inputs=Map.of("steam_generator",distilled,"steam_kinetic_generator",steam,"condenser",steam,
                "steam_repressurizer",steam,"solar_distiller",Fluids.WATER,"semifluid_generator",gas,
                "fermenter",biomass,"fluid_heat_generator",gas);
        for (var entry:inputs.entrySet()) {
            String id=entry.getKey();
            place(level,id);
            H view=lookup(level,Direction.UP);
            check(view!=null && lookup(level,null)==null,"missing oriented thermal tank "+id);
            transaction(null,true,tx->{
                check(insert(view,Fluids.LAVA,unit,tx)==0,"accepted lava "+id);
                check(insert(view,entry.getValue(),67*unit,tx)==67*unit,"rejected valid liquid "+id);
                check(extract(view,entry.getValue(),false,unit,tx)==0,"thermal input extracted "+id);
            });
            if (id.equals("steam_kinetic_generator")) {
                transaction(null,true,tx->check(insert(view,distilled,138*unit,tx)==138*unit,"turbine water input"));
                transaction(null,false,tx->check(extract(view,distilled,false,limit,tx)==138*unit,"water rollback"));
                transaction(null,true,tx->check(extract(view,distilled,false,limit,tx)==138*unit,"water output"));
            } else if (id.equals("solar_distiller") || id.equals("fermenter") || id.equals("condenser")) {
                var output=id.equals("fermenter") ? gas : distilled;
                update(level,POS,tag->{
                    tag.putString("out",BuiltInRegistries.FLUID.getKey(output).toString());
                    tag.putInt("stored",165);
                });
                transaction(null,true,tx->{
                    check(insert(view,output,unit,tx)==0,"output accepts input "+id);
                    check(extract(view,output,false,limit,tx)==165*unit,"output rejected "+id);
                });
            }
            var tag=level.getBlockEntity(POS).saveCustomOnly(level.registryAccess());
            check(tag.getIntOr("amount",0)==67 && tag.getIntOr("stored",-1)==0,"mixed input/output "+id);
        }
        // Exactly one mB through the boiler, including the 100:1 expansion and scale.
        for (boolean hot:new boolean[]{false,true}) {
            var result=hot ? fluid("ic2:superheated_steam") : steam;
            setup(result,24);
            place(level,"steam_generator");
            level.setBlockAndUpdate(POS.west(),block("fluid_heat_generator").defaultBlockState().setValue(
                    net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING,Direction.EAST));
            update(level,POS.west(),tag->tag.putInt("heat",hot ? 200 : 100));
            update(level,POS,tag->{
                tag.putFloat("temperature",hot ? 374f : 100f);
                tag.putInt("flow",1);
                tag.putInt("pressure",hot ? 220 : 0);
            });
            var boiler=level.getBlockEntity(POS);
            H inlet=lookup(level,Direction.DOWN);
            transaction(null,true,tx->check(insert(inlet,hot?distilled:Fluids.WATER,2*unit,tx)==2*unit,
                    "boiler input"));
            tick(level,boiler.getType());
            var written=boiler.saveCustomOnly(level.registryAccess());
            check(written.getIntOr("amount",-1)==1 && written.getIntOr("scale",-1)==(hot?0:1)
                    && foreignAmount()==124 && foreignFluid()==result,"boiler output "+written+", external "+foreignAmount());
        }
    }

    final void run(ServerLevel level) {
        check(level.isEmptyBlock(POS),"test position occupied");
        try {
            for (var entry:CAPACITIES.entrySet()) {
                place(level,entry.getKey());
                transactions(level,entry.getValue());
            }
            place(level,"iron_tank");
            slots(level);
            cells(level);
            H cached=lookup(level,Direction.NORTH);
            var sample = BuiltInRegistries.FLUID.getOptional(SAMPLE_ID).orElseThrow();
            contents(level,"",0);
            transaction(null,true,tx->check(insert(cached,sample,1793*unit,tx)==1793*unit,"foreign fluid insertion"));
            saved(level,SAMPLE_ID.toString(),1793);
            transaction(null,true,tx->check(extract(cached,sample,false,413*unit,tx)==413*unit,"foreign withdrawal"));
            saved(level,SAMPLE_ID.toString(),1380);
            int tested=0;
            for (var key:BuiltInRegistries.FLUID.keySet()) {
                if (!key.getNamespace().equals("ic2") && !key.equals(Identifier.withDefaultNamespace("water"))
                        && !key.equals(Identifier.withDefaultNamespace("lava"))) continue;
                var fluid=BuiltInRegistries.FLUID.getOptional(key).orElseThrow();
                contents(level,key.toString(),17);
                expect(cached,fluid,17,32000);
                transaction(null,true,tx->check(extract(cached,fluid,false,13*unit,tx)==13*unit,"fluid "+key));
                saved(level,key.toString(),4);
                tested++;
            }
            check(tested>=20,"expected 18 IC2 and 2 vanilla fluids, tested "+tested);
            for (String unknown:new String[]{"missing_mod:water","water","bad fluid"}) {
                contents(level,unknown,800);
                expect(cached,Fluids.EMPTY,0,32000);
                transaction(null,true,tx->check(extract(cached,Fluids.WATER,false,limit,tx)==0,"unknown variant"));
                saved(level,unknown,800);
            }
            contents(level,"minecraft:water",500);
            var stale=(FluidPort)level.getBlockEntity(POS);
            place(level,"iron_tank");
            contents(level,"minecraft:water",901);
            transaction(null,true,tx->{
                check(extract(cached,Fluids.WATER,false,limit,tx)==0,"stale handler");
                check(insert(cached,Fluids.WATER,limit,tx)==0,"stale write");
            });
            check(stale.drain("minecraft:water",500,false)==0 && stale.fill("minecraft:water",500,false)==0,
                    "stale direct port");
            expect(cached,Fluids.EMPTY,0,0);
            expect(lookup(level,Direction.NORTH),Fluids.WATER,901,32000);
            saved(level,"minecraft:water",901);
            for (String id:new String[]{"wooden_storage_box","bronze_pipe_medium","item_buffer"}) {
                place(level,id);
                check(lookup(level,Direction.NORTH)==null,"unexpected tank handler on "+id);
            }
            pipes(level);
            ReactorLinkProbe.arm(this,level);
        } finally {
            level.setBlockAndUpdate(POS,Blocks.AIR.defaultBlockState());
        }
    }
}
