package ic2test.world;

import ic2.api.energy.EnergyNode;
import ic2.api.transport.FluidPort;
import ic2.port.MachineContainers;
import ic2.port.matter.MatterMenu;
import ic2.port.matter.MatterLayout;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;
import ic2.port.reactor.HeatExchangerEntity;
import ic2.port.reactor.ReactorEntity;
import ic2.port.reactor.ReactorLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static ic2.port.matter.MatterLayout.Field.*;
import static ic2test.world.NaturalProgression.full;
import static ic2test.world.NaturalProgression.id;

/** Physical structures on the temporary server, using blocks paid for from the same inventory. */
final class LateFacilities {
    private final LateGame game;
    private final BlockPos stove=new BlockPos(12,185,12);
    private AbstractFurnaceBlockEntity furnace;
    private int smeltTicks, fuels;
    private final ServerLevel level;
    LateFacilities(LateGame game) { this.game=game; level=game.level; }

    private static void check(boolean ok,String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    BlockEntity place(BlockPos pos,String key) {
        var stack=game.take(key);
        var block=((BlockItem)stack.getItem()).getBlock();
        check(id(stack).equals(full(key)) && level.isEmptyBlock(pos) && level.setBlockAndUpdate(pos,block.defaultBlockState())
                && level.getBlockState(pos).is(block),"Cannot place "+stack+" at "+pos);
        game.note("place",id(stack),1);
        return level.getBlockEntity(pos);
    }

    @SuppressWarnings({"rawtypes","unchecked"})
    void tick(BlockPos pos) {
        var tile=level.getBlockEntity(pos);
        var state=level.getBlockState(pos);
        BlockEntityTicker ticker=state.getTicker(level,tile.getType());
        ticker.tick(level,pos,state,tile);
    }

    void insert(Container tile,int slot,ItemStack stack) {
        check(tile.getItem(slot).isEmpty() && tile.canPlaceItem(slot,stack),"Rejected "+stack+" into "+slot);
        tile.setItem(slot,stack);
        game.note("load",id(stack),stack.getCount());
    }

    void workshop() {
        place(stove.west(),"crafting_table");
        furnace=(AbstractFurnaceBlockEntity)place(stove,"furnace");
    }

    private int burnTime() {
        return furnace.saveCustomOnly(level.registryAccess()).getIntOr("lit_time_remaining",0);
    }

    void fire(ItemStack stack) {
        String item=id(stack);
        var input=new SingleRecipeInput(stack.copy());
        var recipe=level.recipeAccess().getRecipeFor(RecipeType.SMELTING,input,level)
                .orElseThrow(()->new AssertionError("Cannot smelt "+item)).value();
        check(furnace.isEmpty() && furnace.canPlaceItem(0,stack),"Furnace busy or rejected "+item);
        furnace.setItem(0,stack);
        int remaining=burnTime();
        if (remaining<=recipe.cookingTime()) {
            var fuel=game.take("coal");
            check(furnace.canPlaceItem(1,fuel),"Rejected coal");
            furnace.setItem(1,fuel);
            fuels++;
        }
        for (int i=0;i<recipe.cookingTime();i++) tick(stove);
        smeltTicks+=recipe.cookingTime();
        var product=furnace.removeItemNoUpdate(2);
        check(furnace.isEmpty() && ItemStack.matches(product,recipe.assemble(input)),
                "Furnace failed on "+item+" after "+recipe.cookingTime()+" ticks, fuel "+remaining+" -> "+burnTime());
        game.note("smelt:"+item,id(product),product.getCount());
        game.save(product);
    }

    void fuelReport() {
        // The ignition tick cooks one step before burn time starts counting down.
        int left=Math.max(0,burnTime()-1);
        check(smeltTicks+left==fuels*1600,"Unbalanced smelting "+smeltTicks+" + "+left+" from "+fuels);
        game.note("furnace_fuel","coal",fuels);
        game.note("ticks","furnace",smeltTicks);
        game.note("leftover_fuel","furnace_ticks",left);
    }

    void portal() {
        var base=new BlockPos(5,168,13);
        for (int x=0;x<2;x++) {
            place(base.east(x),"obsidian");
            place(base.east(x).above(4),"obsidian");
        }
        for (int y=1;y<=3;y++) {
            place(base.west().above(y),"obsidian");
            place(base.east(2).above(y),"obsidian");
        }
        game.save(game.use(game.take("flint_and_steel"),base,Direction.UP));
        for (int x=0;x<2;x++) for (int y=1;y<=3;y++)
            check(level.getBlockState(base.east(x).above(y)).is(Blocks.NETHER_PORTAL),"Inactive portal");
        game.note("portal","active",1);
    }

    void reactor() {
        var center=new BlockPos(8,201,8);
        for (int x=0;x<=1;x++) for (int z=0;z<=1;z++) level.getChunk(x,z);
        var core=(ReactorEntity)place(center,"ic2:nuclear_reactor");
        for (var face:Direction.values()) place(center.relative(face),"ic2:reactor_chamber");
        for (int dx=-2;dx<=2;dx++) for (int dy=-2;dy<=2;dy++) for (int dz=-2;dz<=2;dz++) {
            if (Math.max(Math.abs(dx),Math.max(Math.abs(dy),Math.abs(dz)))!=2) continue;
            var p=center.offset(dx,dy,dz);
            String name=p.equals(center.east(2)) ? "redstone_port"
                    : p.equals(center.above(2)) ? "access_hatch"
                    : p.equals(center.west(2)) ? "fluid_port" : "vessel";
            place(p,"ic2:reactor_"+name);
        }
        for (int i=0;i<20;i++) tick(center);
        check(core.fluidCooled(),"Unsealed reactor");
        var port=(FluidPort)level.getBlockEntity(center.west(2));
        insert(core,ReactorLayout.COLD_INPUT,game.take("ic2:coolant_cell"));
        insert(core,0,game.take("ic2:uranium_fuel_rod"));
        insert(core,1,game.take("ic2:heat_vent"));
        place(center.east(3),"redstone_block");
        for (int i=0;i<20;i++) tick(center);
        check(core.fluidCooled() && core.availableEu()==0 && core.euPerTick()==0 && core.heat()==0
                && core.getItem(0).getDamageValue()==1,"Reactor did not run in liquid mode");
        var empty=core.removeItemNoUpdate(ReactorLayout.EMPTY_OUTPUT);
        check(id(empty).equals("ic2:fluid_cell") && empty.getCount()==1,"Coolant cell was not returned");
        game.save(empty);
        long hot=port.drain("ic2:hot_coolant",1000,true);
        check(hot==8,"Hot coolant "+hot);
        game.note("reactor","rod_wear",1);
        game.note("reactor","hot_mB",hot);
        game.harvest(center.east(3),"iron_pickaxe");
        level.removeBlock(center.east(3),false);
        var outlet=center.west(3);
        var exchanger=(HeatExchangerEntity)place(outlet,"ic2:liquid_heat_exchanger");
        for (int i=0;i<8;i++) insert(exchanger,i,game.take("ic2:heat_conductor"));
        insert(exchanger,14,game.take("ic2:fluid_pulling_upgrade"));
        insert(exchanger,15,game.take("ic2:fluid_ejector_upgrade"));
        tick(outlet);
        check(port.drain("ic2:hot_coolant",1000,true)==0,"Pulling upgrade");
        tick(outlet);
        check(port.fill("ic2:coolant",10000,true)==9004,"First return");
        int hu=exchanger.drawHeat(100);
        check(hu==80,"Hot coolant exchange "+hu);
        tick(outlet);
        // All manual block ticks share one server time. The second 80 HU must remain buffered.
        var data=exchanger.saveCustomOnly(level.registryAccess());
        check(exchanger.drawHeat(100)==0 && data.getIntOr("ic2Heat",-1)==80,"Exchanger rate or buffer");
        check(port.drain("ic2:hot_coolant",1000,true)==0 && port.fill("ic2:coolant",10000,true)==9000,
                "Coolant did not balance");
        for (int i=0;i<20;i++) tick(center);
        check(core.getItem(0).getDamageValue()==1 && core.heat()==0,"Reactor did not stop");
        game.note("HU","liquid_heat_exchanger",hu);
        game.note("HU:left","liquid_heat_exchanger",80);
        game.note("fluid_mB","ic2:hot_coolant",hot);
        game.note("fluid_mB","ic2:coolant",hot);
    }

    void power(BlockPos pos,MatterMenu.Source device,int amount) {
        while (amount>0) {
            int packet=Math.min(32,amount);
            game.machines.supply((EnergyNode)device,packet,device.panel());
            tick(pos);
            amount-=packet;
        }
    }

    private void generate(BlockPos pos,MatterMenu.Source generator,int volume) {
        int required=1000000*volume;
        int scrap=0;
        if (Files.exists(Path.of("scrap.scratch"))) {
            game.machines.install("recycler");
            // One scrap amplifies 5,000 paid EU sixfold (25,000 extra EU).
            scrap=required/30000;
        }
        int remaining=scrap, paid=required-scrap*25000;
        int ticks=0;
        while (paid>0) {
            if (remaining>0 && generator.getItem(0).isEmpty()) {
                int quantity=remaining>=9?Math.min(64,remaining/9):remaining;
                String item=remaining>=9?"ic2:scrap_box":"ic2:scrap";
                insert(generator,0,game.batch(item,quantity));
                remaining-=quantity*(remaining>=9?9:1);
            }
            int amount=Math.min(32,Math.min(paid,((EnergyNode)generator).demandedEu()));
            check(amount>0,"Generator stalled");
            power(pos,generator,amount);
            paid-=amount;
            ticks++;
        }
        check(generator.field(TANK)==volume && generator.field(EU)==0 && generator.field(SCRAP)==0
                && generator.getItem(0).isEmpty() && remaining==0,"UU generation: "+generator.field(TANK)
                +" mB, "+generator.field(EU)+" EU, "+generator.field(SCRAP)+" scrap");
        game.note("ticks","matter_generator",ticks);
        game.note("amplifier","scrap",scrap);
        game.note("amplifier","bonus_eu",scrap*25000L);
    }

    static final BlockPos SCANNER_POS=new BlockPos(5,213,9);
    void matter() throws IOException {
        var start=SCANNER_POS;
        var scan=(MatterMenu.Source)place(start,"ic2:scanner_machine");
        var storage=(MatterMenu.Source)place(start.east(),"ic2:pattern_storage");
        var rep=(MatterMenu.Source)place(start.east(2),"ic2:replicator");
        var generator=(MatterMenu.Source)place(start.east(3),"ic2:matter_generator");
        insert(scan,2,game.take("ic2:crystal_memory"));
        insert(scan,0,game.take("diamond"));
        game.stage("scan diamond");
        for (int i=0;i<3300;i++) {
            power(start,scan,256);
            check(scan.field(EU)==0 && (i==3299)==scan.getItem(0).isEmpty(),"Scanner at tick "+i);
        }
        check(scan.field(STATE)==MatterLayout.Scan.COMPLETED.ordinal() && scan.event(1)
                && storage.field(SIZE)==0,"Disk write");
        insert(storage,2,scan.removeItemNoUpdate(2));
        int diamond=BuiltInRegistries.ITEM.getId(Items.DIAMOND);
        check(storage.event(3) && storage.field(SIZE)==1 && storage.field(ITEM)==diamond
                && !storage.event(3),"Pattern import or duplicate");
        game.save(storage.removeItemNoUpdate(2));
        double expected=Double.parseDouble(Files.readString(Path.of("diamond.scratch")))*0.01;
        double cost=Float.intBitsToFloat(rep.field(COST));
        game.stage("replication price "+cost+" mB");
        check(rep.field(ITEM)==diamond && Math.abs(cost-expected)<0.00001,
                "Unexpected diamond price "+cost+" vs "+expected);
        int volume=(int)Math.ceil(expected);
        generate(start.east(3),generator,volume);
        insert(generator,5,game.take("ic2:fluid_ejector_upgrade"));
        tick(start.east(3));
        check(generator.field(TANK)==0 && rep.field(TANK)==volume,"UU upgrade transfer");
        game.note("fluid_mB","ic2:uu_matter",volume);
        check(rep.event(4) && rep.field(MODE)==1,"Select one copy");
        int duration=(int)Math.ceil(expected*10);
        for (int i=0;i<duration;i++) {
            check(rep.getItem(1).isEmpty(),"Early output");
            power(start.east(2),rep,512);
            check(rep.field(EU)==0,"Replicator stalled at "+i);
        }
        tick(start.east(2));
        var saved=((BlockEntity)rep).saveCustomOnly(level.registryAccess());
        double surplus=saved.getDoubleOr("surplus",-1);
        check(rep.field(MODE)==0 && rep.field(TANK)==0 && Math.abs(surplus+expected-volume)<1e-9,
                "Lost UU fraction: "+surplus+" at "+expected);
        var out=rep.removeItemNoUpdate(1);
        check(out.is(Items.DIAMOND) && out.getCount()==1 && out.getComponentsPatch().isEmpty(),"Not one diamond "+out);
        game.note("ticks","scanner_machine",3300);
        game.note("ticks","replicator",duration);
        game.note("UU_nB","spent",Math.round(expected*1000000));
        game.note("UU_nB","retained",Math.round(surplus*1000000));
        game.note("replicated",id(out),out.getCount());
        game.save(out);
        var sample=ChestProbe.firstIridium(game);
        check(scan.canPlaceItem(0,sample),"Scanner rejects natural iridium "+sample);
        game.note("chest_sample",id(sample),sample.getCount());
        game.save(sample);
    }

    void stone() {
        var start=new BlockPos(5,190,5);
        game.machines.enrich("ic2:cf_powder",1,"ic2:foam_sprayer");
        for (int i=0;i<5;i++) {
            place(start.east(i).below(),"cobblestone");
            place(start.east(i),"ic2:iron_scaffold");
        }
        String tool="ic2:foam_sprayer";
        var spray=game.take(tool);
        check(MachineContainers.portableAmount(tool,spray)==1000,"Sprayer not filled");
        game.setYRot(0);
        game.setYHeadRot(0);
        game.setXRot(0);
        spray=game.use(spray,start,Direction.NORTH);
        int remaining=MachineContainers.portableAmount(tool,spray);
        check(remaining==500,"Sprayer remainder "+remaining);
        game.note("fluid_mB","ic2:construction_foam_left",remaining);
        game.save(spray);
        for (int i=0;i<5;i++) {
            var pos=start.east(i);
            var hit=new BlockHitResult(Vec3.atCenterOf(pos),Direction.NORTH,pos,false);
            game.setPos(Vec3.atCenterOf(pos.north()));
            var sand=game.take("sand");
            game.setItemInHand(InteractionHand.MAIN_HAND,sand);
            check(level.getBlockState(pos).useItemOn(sand,level,game,InteractionHand.MAIN_HAND,hit).consumesAction()
                    && sand.isEmpty(),"No reinforced foam at "+pos);
            game.harvest(pos,"diamond_pickaxe");
            level.removeBlock(pos,false);
        }
        check(game.count("ic2:reinforced_stone")==5,"Missing reinforced stone");
    }
}
