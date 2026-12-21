package ic2.port.worldgen;

import ic2.port.config.ExperimentalConfig;
import ic2.port.worldgen.WorldRules.Distribution;
import ic2.port.worldgen.WorldRules.Grove;
import ic2.port.worldgen.WorldRules.Ore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class WorldRulesTest {
    @TempDir Path directory;

    private void config(String contents) throws IOException {
        Files.writeString(directory.resolve("IC2.ini"),contents);
        ExperimentalConfig.load(directory);
    }

    @AfterEach void reset() throws IOException {
        Files.deleteIfExists(directory.resolve("IC2.ini"));
        ExperimentalConfig.load(directory);
    }

    @Test void additionalCopperRequiresAnExplicitOptInEvenWithAnExistingIni() throws IOException {
        config("[worldgen / copper]\nenabled=true\n");
        assertFalse(Ore.COPPER.settings().active());
        for (boolean enabled : List.of(false,true)) for (boolean additional : List.of(false,true)) {
            config("[worldgen / copper]\nenabled="+enabled+"\nadditional="+additional+"\n");
            var ore=Ore.COPPER.settings();
            assertEquals(enabled && additional,ore.active());
            assertEquals(new WorldRules.Band(0,68,15f,Distribution.SMOOTH),ore.band(63,319));
            assertEquals(10,ore.size());
            assertTrue(Ore.TIN.settings().active());
        }
    }

    @Test void seaLevelScalesDensityAndHeightsFromZeroAndNeverUsesNegativeBuildHeight() throws IOException {
        config("[worldgen]\noreDensityFactor=.5\n[worldgen / tin]\nminHeight=10\nsize=7\ncount=12\ndistribution=RAMP\n");
        var tin=Ore.TIN.settings();
        assertEquals(7,tin.size());
        assertEquals(new WorldRules.Band(10,40,6f,Distribution.RAMP),tin.band(63,319));
        assertEquals(new WorldRules.Band(15,60,9f,Distribution.RAMP),tin.band(95,319));
        assertEquals(new WorldRules.Band(5,20,3f,Distribution.RAMP),tin.band(31,319));
        config("[worldgen]\nnormalizeHeight=false\n");
        assertEquals(new WorldRules.Band(0,40,25f,Distribution.UNIFORM),Ore.TIN.settings().band(95,319));
        config("[worldgen]\noreDensityFactor=0\ntreeDensityFactor=0\n");
        assertFalse(Grove.settings().active("minecraft:overworld"));
        for (var ore:Ore.values()) assertFalse(ore.settings().active());
    }

    @Test void allProfilesStayInHalfOpenBoundsAndRetainTheirBias() {
        for (var profile:Distribution.values()) {
            var random=new Random(174);
            int low=0,high=0;
            for (int i=0; i<10000; i++) {
                assertEquals(0,profile.sample(random,1));
                int y=profile.sample(random,64);
                assertTrue(y>=0 && y<64);
                if (y<16) low++;
                if (y>=48) high++;
            }
            switch (profile) {
                case UNIFORM -> assertTrue(low>2300 && high>2300);
                case TRIANGLE,SMOOTH -> assertTrue(low<1700 && high<1700);
                case RAMP -> assertTrue(low>4000 && high<800);
                case REVRAMP -> assertTrue(high>4000 && low<800);
            }
        }
    }

    @Test void mixedCornersAndDimensionBlacklist() throws IOException {
        config("[worldgen]\nrubberTreeBlacklist=0,-1,1,test:moon\n");
        var trees=Grove.settings();
        for (String id:List.of("minecraft:overworld","minecraft:the_nether","minecraft:the_end","test:moon"))
            assertFalse(trees.active(id));
        var grove=new Grove(true,1,Set.of());
        int mixed=0, forest=0, swamp=0;
        for (int x=-50; x<50; x++) for (int z=-50; z<50; z++) {
            var random=WorldRules.Stream.RUBBER.random(42,x,z);
            assertEquals(0,grove.attempts(random,0,0));
            mixed+=grove.attempts(random,0,8);
            forest+=grove.attempts(random,0,15);
            swamp+=grove.attempts(random,15,0);
        }
        assertTrue(mixed>0 && forest>mixed && swamp>forest);
    }

    @Test void allVeinsMatchTheOriginalForgeWorldPerChunkAndHeight() throws IOException {
        config("[worldgen / copper]\nadditional=true\n");
        for (int seed:List.of(42,174)) {
            compareToForge(seed,false);
            compareToForge(seed,true);
        }
    }

    private static void compareToForge(int seed, boolean partitioned) throws IOException {
        // The fixture has a continuous stone layer from Y=0 to Y=62. Cover the extra negative
        // neighbor used by the original +8 decoration offset, and preserve overlap order.
        int[][][] chunks=new int[13][13][4];
        int[][] heights=new int[256][4];
        var occupied=new BitSet(208*208*63);
        var columns=List.of(Ore.COPPER,Ore.TIN,Ore.LEAD,Ore.URANIUM);
        var metals=List.of(Ore.values());
        OreVeins.DepositTerrain terrain=(index,px,y,pz) -> {
            int cx=px+96, cz=pz+96;
            if (cx<0 || cz<0 || cx>=208 || cz>=208 || y>=63) return false;
            int key=(cx*208+cz)*63+y;
            if (occupied.get(key)) return false;
            occupied.set(key);
            int column=columns.indexOf(metals.get(index));
            chunks[cx>>4][cz>>4][column]++;
            heights[y][column]++;
            return true;
        };
        if (partitioned) {
            var deposits=metals.stream().map(Ore::settings).toList();
            // Deliberately reverse the schedule. No feature may touch another chunk.
            for (int x=6; x>=-6; x--) for (int z=6; z>=-6; z--) {
                int tx=x, tz=z;
                OreVeins.populate(deposits,seed,x,z,63,319,(index,px,y,pz) -> {
                    assertEquals(tx,px>>4);
                    assertEquals(tz,pz>>4);
                    return terrain.replace(index,px,y,pz);
                });
            }
        } else {
            for (int x=-7; x<=6; x++) for (int z=-7; z<=6; z++) for (Ore ore:metals)
                OreVeins.decorate(ore.settings(),seed,x,z,63,319,
                        (px,y,pz) -> terrain.replace(ore.ordinal(),px,y,pz));
        }
        Path file=Path.of("tools/legacy/worldgen-stone-"+seed+".tsv");
        var rows=Files.readAllLines(Files.isRegularFile(file) ? file : Path.of("..").resolve(file));
        assertEquals(1+169+256,rows.size());
        for (String row:rows.subList(1,rows.size())) {
            var field=row.split("\t");
            int x=Integer.parseInt(field[1]), z=Integer.parseInt(field[2]);
            int[] actual=field[0].equals("height") ? heights[x] : chunks[x+6][z+6];
            for (int i=0; i<4; i++)
                assertEquals(Integer.parseInt(field[4+i]),actual[i],seed+" "+columns.get(i)+" "+row);
        }
    }
}
