package ic2.port.steam;

import ic2.api.energy.EnergyNode;
import ic2.port.energy.EnergyGrid;
import ic2.port.energy.EnergyGrid.Point;
import ic2.port.generation.TurbineOutput;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.*;

/** Steam turbine, converter and real grid pass for all measurements from LegacyTurbineProbe. */
final class LegacyTurbineTest {
    private static final Point SOURCE = new Point(0,0,0);
    private static final Point STORAGE = new Point(1,0,0);
    private static final class Generator implements EnergyNode, EnergyGrid.PacketLimits {
        final TurbineOutput motor = new TurbineOutput();
        double fraction;
        @Override public int sourceTier() { return Math.max(2,EnergyNode.tierFor(motor.peak())); }
        @Override public int availableEu() { return motor.offered(); }
        @Override public int sourcePackets() { return motor.count(0); }
        @Override public int packetLimit(int index, int nominal) { return motor.limit(index,0); }
        @Override public void extractEu(int amount) { motor.draw(amount); }
    }

    private static final class Sink implements EnergyNode {
        int stored, tier = 4;
        final List<Integer> payments = new ArrayList<>();
        @Override public int sinkTier() { return tier; }
        @Override public int demandedEu() { return 40_000_000 - stored; }
        @Override public void insertEu(int amount) { stored += amount; payments.add(amount); }
    }

    static Stream<Arguments> examples() throws Exception {
        Path p = Path.of("tools/legacy/turbines.tsv");
        if (!Files.exists(p)) p = Path.of("..").resolve(p);
        var lines = Files.readAllLines(p);
        assertEquals(865,lines.size());
        var groups = new LinkedHashMap<String,List<String[]>>();
        for (String line : lines.subList(1,lines.size())) {
            String[] parts = line.split("\t");
            assertEquals(13,parts.length);
            String name = String.join(" ",Arrays.copyOf(parts,6));
            groups.computeIfAbsent(name,key -> new ArrayList<>()).add(parts);
        }
        assertEquals(32,groups.size());
        return groups.entrySet().stream().map(e -> Arguments.of(e.getKey(),e.getValue()));
    }

    @ParameterizedTest(name="{0}")
    @MethodSource("examples")
    void realSteamOutput(String line, List<String[]> rows) {
        var random = new Random(4);
        var turbine = new SteamMachine(SteamMachine.Type.STEAM_KINETIC_GENERATOR);
        var generator = new Generator();
        var sink = new Sink();
        var grid = new EnergyGrid();
        Map<Point,EnergyNode> nodes = new LinkedHashMap<>();
        nodes.put(SOURCE,generator);
        assertEquals(27,rows.size());
        int time = 0;
        for (var row : rows) {
            int tick = Integer.parseInt(row[6]);
            String phase = line + " tick " + tick;
            assertEquals(++time,tick);
            if (tick == 3 && Boolean.parseBoolean(row[5])) nodes.put(STORAGE,sink);
            int input = Integer.parseInt(row[7]);
            if (input != 0) assertEquals(input,turbine.fill("ic2:"+row[0],input,false),phase);
            turbine.turbine(true,(id,n,cascade) -> n,random);
            assertEquals(Integer.parseInt(row[8]),turbine.input.amount(),phase);
            assertEquals(Integer.parseInt(row[9]),turbine.output.amount(),phase);
            int ku = turbine.takeKinetic(Integer.MAX_VALUE,false);
            assertEquals(Integer.parseInt(row[10]),ku,phase);
            assertEquals(0,turbine.takeKinetic(Integer.MAX_VALUE,false),phase);
            generator.motor.start(ku * .25,generator.fraction,0);
            var report = grid.tick(nodes,tick,true,true);
            assertTrue(report.overloaded.isEmpty(),phase);
            assertEquals(Double.parseDouble(row[12]),generator.motor.production(),1e-8,phase);
            generator.fraction = generator.motor.finish(generator.fraction);
            assertEquals(Double.parseDouble(row[11]),sink.stored + generator.fraction,1e-8,phase);
            assertEquals(0,generator.availableEu(),phase);
            if (tick == 2) {
                var loaded = new Generator();
                loaded.motor.restore(generator.motor.delay(),generator.motor.queued());
                loaded.fraction = generator.fraction;
                generator = loaded;
                nodes.put(SOURCE,generator);
            }
        }
    }

    @Test void originalPacketsRemainSeparateAndDoNotOverloadTierThree() {
        var generator = new Generator();
        var sink = new Sink();
        sink.tier = 3;
        generator.motor.restore(0,300);
        generator.motor.start(300,0,0);
        var grid = new EnergyGrid();
        var report = grid.tick(Map.of(SOURCE,generator,STORAGE,sink),3,true,true,Set.of(SOURCE));
        assertTrue(report.overloaded.isEmpty());
        assertEquals(3,report.measurement(SOURCE).voltage());
        assertEquals(List.of(300,300),sink.payments);
        assertEquals(0,generator.motor.finish(0));
        assertEquals(0,generator.availableEu());
        generator.motor.start(0,0,0);
        assertEquals(0,generator.availableEu());
    }

    @Test void creditCanOnlyBeSpentOnceWhenTheSinkFillsDuringStartup() {
        var output = new TurbineOutput();
        output.restore(0,300.5);
        output.start(300,.75,0);
        assertEquals(301,output.limit(0,0));
        assertEquals(300,output.limit(1,0));
        output.draw(301);
        assertEquals(.25,output.finish(.75));
        assertThrows(IllegalArgumentException.class,() -> output.draw(1));
        output.start(.5,.25,0);
        assertEquals(.75,output.finish(.25));
        output.start(.25,.75,0);
        output.draw(1);
        assertEquals(0,output.finish(.75));
    }

    @Test void savedPacketAndTwoNewPulsesNeverOverflowOrMerge() {
        var output = new TurbineOutput();
        output.restore(0,2000);
        output.start(300,0,512);
        assertEquals(3,output.count(512));
        assertEquals(512,output.limit(0,512));
        assertEquals(2000,output.limit(1,512));
        assertEquals(300,output.limit(2,512));
        output.restore(0,Double.MAX_VALUE);
        output.start(Integer.MAX_VALUE,.25,123);
        assertEquals(Integer.MAX_VALUE - 123,output.offered());
        output.draw(output.offered());
        assertEquals(.25,output.finish(.25));
        output.restore(-1,Double.NaN);
        output.start(Double.POSITIVE_INFINITY,0,0);
        assertEquals(0,output.offered());
    }
}
