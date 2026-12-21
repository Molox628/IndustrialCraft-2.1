package ic2test.world;

import ic2.api.energy.EnergyNode;
import ic2.port.MachineContainers;
import ic2.port.logic.Machine;
import ic2.port.logic.MachineCanner;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;

import static ic2test.world.NaturalProgression.id;

/** Serial jobs with real machine ticks, a coal-fired generator and a BatBox buffer. */
final class LateMachines {
    private final LateGame game;
    private final Map<String,Station> stations=new HashMap<>();
    private final Map<String,Long> consumption=new java.util.TreeMap<>();
    private long produced, heatUsed;
    private Station generator, storage;

    private static final class Station extends SimpleContainer implements MachineContainers {
        final Machine logic;
        Station(String name) {
            super(11);
            logic=new Machine(name);
        }
        @Override public String item(int slot) { return id(getItem(slot)); }
        void tick() { logic.tick(this); }
    }
    LateMachines(LateGame game) { this.game=game; }

    void install(String name) {
        if (stations.containsKey(name)) return;
        var machine=game.take("ic2:"+name);
        if (!id(machine).equals("ic2:"+name)) throw new AssertionError(machine);
        var station=new Station(name);
        stations.put(name,station);
        if (name.equals("generator")) generator=station;
        if (name.equals("batbox")) storage=station;
        if (name.equals("electric_heat_generator")) station.setItem(0,game.take("ic2:coil"));
        game.note("install",name,1);
    }

    boolean installed(String key) { return stations.containsKey(key); }

    // Whole fuel items, including ignition and the final paid tick. No unlimited source.
    private void coal() {
        generator.setItem(0,game.take("coal"));
        long start=storage.logic.energy();
        int ticks=0;
        do {
            generator.tick();
            generator.logic.transferTo(storage.logic,32);
            if (++ticks>5000) throw new AssertionError("Blocked generator");
        } while (generator.count(0)>0 || generator.logic.fuel()>0 || generator.logic.energy()>0);
        long generation=storage.logic.energy()-start;
        if (generation!=4000) throw new AssertionError("Coal EU "+generation);
        produced+=generation;
        game.note("fuel","coal",1);
    }

    // One low-voltage packet followed by one actual recipient tick.
    void supply(EnergyNode sink,int amount,String key) {
        if (amount<=0 || amount>32 || amount>sink.demandedEu()) throw new AssertionError("Overfill "+key);
        if (storage.logic.energy()<32) coal();
        storage.logic.extractEu(amount);
        sink.insertEu(amount);
        consumption.merge(key,(long)amount,Long::sum);
    }

    private void run(Station station) {
        var m=station.logic;
        if (m.id().equals("blast_furnace")) {
            var heater=stations.get("electric_heat_generator");
            if (m.requestedHeat(station)>0) {
                run(heater);
                int hu=heater.logic.drawHeat(m.requestedHeat(station));
                m.addHeat(hu);
                heatUsed+=hu;
            }
            station.tick();
            return;
        }
        if (storage.logic.energy()<32) coal();
        storage.tick();
        storage.logic.transferTo(m,32);
        int before=m.energy();
        station.tick();
        consumption.merge(m.id(),(long)(before-m.energy()),Long::sum);
    }

    private Station job(String name,int mode,ItemStack input,ItemStack secondary) {
        var station=stations.get(name);
        if (station==null) throw new AssertionError("Not built: "+name);
        var m=station.logic;
        for (int i=0; i<4 && m.mode()!=mode; i++) m.cycleMode();
        if (m.mode()!=mode || !station.isEmpty()) throw new AssertionError("Busy "+name);
        if (!input.isEmpty() && !m.accepts(0,id(input))) throw new AssertionError(name+" rejects "+input+" in mode "+mode);
        station.setItem(0,input);
        if (!secondary.isEmpty()) {
            if (!m.accepts(2,id(secondary))) throw new AssertionError(name+" rejects "+secondary);
            station.setItem(2,secondary);
        }
        return station;
    }

    void process(String name,int mode,String ingredient,int number,String secondary) {
        var input=game.batch(ingredient,number);
        var extra=secondary.isEmpty() ? ItemStack.EMPTY : game.take(secondary);
        var station=job(name,mode,input,extra);
        if (!secondary.isEmpty()) game.note("feed:"+name,secondary,1);
        for (int tick=0;station.count(0)>0;tick++) {
            if (tick>60000) throw new AssertionError(name+" stalled on "+input+" heat="+station.logic.heat()
                    +" work="+station.logic.progress()+" eu="+station.logic.energy()+" fluid="+station.logic.water());
            if (name.equals("blast_furnace") && station.logic.water()==0 && station.count(2)==0) {
                var empty=station.removeItemNoUpdate(6);
                if (!empty.isEmpty()) {
                    game.note("product:blast_furnace",id(empty),empty.getCount());
                    game.save(empty);
                }
                game.note("feed:blast_furnace","ic2:air_cell",1);
                station.setItem(2,game.take("ic2:air_cell"));
            }
            run(station);
        }
        finish(station,ingredient,number);
    }

    void enrich(String additive,int count,String vessel) {
        var station=job("canner",MachineCanner.EMPTY,ItemStack.EMPTY,game.take("water_bucket"));
        var canner=station.logic.canner();
        for (int i=0;station.count(2)>0;i++) {
            if (i>1000) throw new AssertionError("Cannot unload water");
            run(station);
        }
        finish(station,"water_bucket",1);
        if (!station.logic.cannerEvent(MachineCanner.SWAP) || canner.inputAmount()!=1000)
            throw new AssertionError("Missing water");
        job("canner",MachineCanner.ENRICH,game.batch(additive,count),game.take(vessel));
        game.note("feed:canner",vessel,1);
        for (int i=0;station.count(0)>0;i++) {
            if (i>1000) throw new AssertionError("Cannot enrich "+additive);
            run(station);
        }
        if (canner.inputAmount()!=0 || canner.outputAmount()!=0) throw new AssertionError("Unbottled product");
        finish(station,additive,count);
    }

    private void finish(Station station,String ingredient,int count) {
        if (station.count(0)!=0) throw new AssertionError("Input remains "+ingredient);
        for (int slot:new int[]{1,2,4,5,6}) {
            var result=station.removeItemNoUpdate(slot);
            if (!result.isEmpty()) {
                game.note("product:"+station.logic.id(),id(result),result.getCount());
                game.save(result);
            }
        }
        game.note("feed:"+station.logic.id(),ingredient,count);
    }

    void report() {
        long balance=produced;
        game.note("EU","generator",produced);
        for (var entry:consumption.entrySet()) {
            game.note("EU",entry.getKey(),-entry.getValue());
            balance-=entry.getValue();
        }
        for (var entry:stations.entrySet()) {
            game.note("EU:left",entry.getKey(),entry.getValue().logic.energy());
            balance-=entry.getValue().logic.energy();
        }
        game.note("HU","blast_furnace",heatUsed);
        if (balance!=0) throw new AssertionError("Unbalanced EU "+balance);
    }
}
