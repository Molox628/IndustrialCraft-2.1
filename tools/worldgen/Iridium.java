package ic2test.world;

import ic2.api.energy.EnergyNode;
import ic2.api.energy.HeatSource;
import ic2.port.energy.EnergizedItem;
import ic2.port.matter.MatterLayout;
import ic2.port.matter.MatterMenu;
import ic2.port.reactor.Reactor;
import ic2.port.reactor.ReactorPart;
import java.io.IOException;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

import static ic2.port.matter.MatterLayout.Field.*;
import static ic2test.world.NaturalProgression.id;

/** The ore pattern comes from scanning real ashes, as in crafting-patterns.tsv #331.
 * The copper and uranium bill includes a second standalone reactor dedicated to UU. */
final class Iridium {
    private final LateGame game;
    private final LateFacilities site;
    private final Reactor reactor=new Reactor(3,0);
    private final BlockPos start=LateFacilities.SCANNER_POS;
    private final MatterMenu.Source scan, storage, rep, generator;
    private static final int ORE_MB=120, ROD_LIFETIME=20000;

    Iridium(LateGame game,LateFacilities site) {
        this.game=game;
        this.site=site;
        scan=(MatterMenu.Source)game.level.getBlockEntity(start);
        storage=(MatterMenu.Source)game.level.getBlockEntity(start.east());
        rep=(MatterMenu.Source)game.level.getBlockEntity(start.east(2));
        generator=(MatterMenu.Source)game.level.getBlockEntity(start.east(3));
    }

    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    void run(boolean quantum) throws IOException {
        scanAshes();
        game.stage("ashes to iridium pattern");
        int amount=quantum?52:12;
        nuclearPower(amount);
        game.stage("reactor-powered matter");
        replicate(amount);
        game.stage("iridium copies");
        var drill=game.take("ic2:iridium_drill");
        check(EnergizedItem.charge(drill)==2200,"Drill upgrade charge");
        game.note("workshop",id(drill),1);
        game.save(drill);
        if (quantum) for (String part:List.of("helmet","chestplate","leggings","boots")) {
            var item=game.take("ic2:quantum_"+part);
            check(EnergizedItem.charge(item)==0,"Free charge from armor crafting");
            game.note("workshop",id(item),1);
            game.save(item);
        }
        check(game.issued("ic2:iridium_ore")==amount,"Iridium bill");
        game.stage(quantum?"quantum armor":"iridium drill");
    }

    private void scanAshes() {
        var pos=new BlockPos(10,214,9);
        var burner=(Container)site.place(pos,"ic2:solid_heat_generator");
        // Empty heatsink models a thermal load. Never credit that heat as EU.
        int heat=0;
        for (int i=0;burner.getItem(1).isEmpty();i++) {
            check(i<64,"No ashes");
            site.insert(burner,0,game.take("coal"));
            game.note("solid_fuel","coal",1);
            for (int t=0;t<401;t++) {
                site.tick(pos);
                heat+=((HeatSource)burner).drawHeat(1000);
            }
        }
        var output=burner.removeItemNoUpdate(1);
        check(id(output).equals("ic2:ashes") && output.getCount()==1 && heat>0,"Ash source");
        game.note("HU","solid_heat_generator",heat);
        game.note("product:solid_heat_generator","ic2:ashes",1);
        game.save(output);
        site.insert(scan,0,game.take("ic2:ashes"));
        for (int i=0;i<3300;i++) site.power(start,scan,256);
        check(scan.field(STATE)==MatterLayout.Scan.COMPLETED.ordinal() && scan.event(1)
                && storage.field(SIZE)==2 && scan.getItem(0).isEmpty(),"Ash scan/record");
        check(rep.event(1),"Select second pattern");
        site.tick(start.east(2));
        var ore=BuiltInRegistries.ITEM.getValue(Identifier.parse("ic2:iridium_ore"));
        check(rep.field(ITEM)==BuiltInRegistries.ITEM.getId(ore) && Float.intBitsToFloat(rep.field(COST))==ORE_MB,
                "Ash canonical pattern and price");
        game.note("ticks","scanner_machine",3300);
    }

    private void load(int x,int y,ReactorPart part) {
        var item=game.take("ic2:"+part.id());
        check(!item.isDamaged() && id(item).equals("ic2:"+part.id()),"Bad reactor input");
        reactor.set(x,y,new Reactor.Cell(part));
        game.note("load:power_reactor",id(item),1);
    }

    private void nuclearPower(int ore) {
        // Two 3x3 modules in one 3x6 core, each a quad rod, four overclocked vents
        // and four component vents. Components are taken from the actual workbench.
        game.take("ic2:nuclear_reactor");
        game.note("install","power_reactor",1);
        for (int y=0;y<6;y++) for (int x=0;x<3;x++) {
            if (x==1 && y%3==1) continue;
            load(x,y,x==1 || y%3==1 ? ReactorPart.OVERCLOCKED_HEAT_VENT : ReactorPart.COMPONENT_HEAT_VENT);
        }
        site.insert(generator,6,game.batch("ic2:transformer_upgrade",2));
        var sink=(EnergyNode)generator;
        check(sink.sinkTier()==5,"Matter generator transformer upgrades");
        long required=ore*ORE_MB*1_000_000L;
        long produced=0;
        int cycles=0;
        while (produced<required) {
            for (int y:new int[]{1,4}) load(1,y,ReactorPart.QUAD_URANIUM_FUEL_ROD);
            for (int i=0;i<ROD_LIFETIME;i++) {
                var state=reactor.cycle(true);
                if (state.heat()!=0 || state.euPerTick()!=120) throw new AssertionError("Reactor cycle "+cycles+" "+state);
                // One transfer call per packet. Coalesce generator updates between
                // reactor cycles and tank boundaries, with no pending scrap or boost.
                for (int tick=0;tick<Reactor.PERIOD;tick++) {
                    int remaining=(int)state.euPerTick();
                    while (remaining>0) {
                        int amount=Math.min(remaining,sink.demandedEu());
                        if (amount<=0) throw new AssertionError("Matter generator stalled");
                        sink.insertEu(amount);
                        produced+=amount;
                        remaining-=amount;
                        if (sink.demandedEu()==0) site.tick(start.east(3));
                    }
                }
                cycles++;
            }
            for (int y=0;y<6;y++) for (int x=0;x<3;x++) {
                var cell=reactor.get(x,y);
                check(cell!=null && cell.damage()<=96,"Cooling failure");
                if (x!=1 || y%3!=1) continue;
                check(cell.part()==ReactorPart.DEPLETED_QUAD_URANIUM,"Fuel not depleted");
                var spent=new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("ic2:"+cell.part().id())));
                game.note("product:power_reactor",id(spent),1);
                game.save(spent);
                reactor.set(x,y,null);
            }
        }
        site.tick(start.east(3));
        check(produced==required && generator.field(EU)==0 && generator.field(TANK)==0 && rep.field(TANK)==ore*ORE_MB,
                "Unbalanced reactor/UU supply "+produced+" / "+rep.field(TANK));
        game.note("power_reactor","cycles",cycles);
        game.note("power_reactor","EU",produced);
        game.note("power_reactor","uu_mB",ore*ORE_MB);
    }

    private void replicate(int amount) {
        int ticks=0;
        for (int i=0;i<amount;i++) {
            check(rep.event(4),"Start iridium copy");
            int time=0;
            while (rep.getItem(1).isEmpty()) {
                check(++time<=1201,"Replication stalled");
                site.power(start.east(2),rep,512);
                ticks++;
            }
            var out=rep.removeItemNoUpdate(1);
            check(rep.field(EU)==0 && rep.field(MODE)==0 && id(out).equals("ic2:iridium_ore") && out.getCount()==1,
                    "Incorrect iridium output");
            game.note("replicated",id(out),1);
            game.save(out);
        }
        check(rep.field(TANK)==0 && ticks==1200*amount,"Unexpected iridium timing "+ticks);
        game.note("ticks","replicator",ticks);
    }
}
