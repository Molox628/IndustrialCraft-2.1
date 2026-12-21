package ic2.port.logic;

import ic2.port.PrivateReference;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static ic2.port.logic.MachineProcessor.*;
import static org.junit.jupiter.api.Assertions.*;

final class MachineProcessorTest {
    private static final String AIR = "minecraft:air", WATER = "minecraft:water", CAN = "ic2:tin_can";
    private final Slots slots = new Slots();

    private static final class Slots implements Machine.Slots {
        final String[] items = new String[11];
        final int[] counts = new int[11];
        int water;
        Slots() { Arrays.fill(items,AIR); }
        public String item(int index) { return items[index]; }
        public int count(int index) { return counts[index]; }
        public void set(int index,String id,int count) {
            assertEquals(count == 0,id.equals(AIR));
            assertTrue(count >= 0 && count <= maxStack(id));
            items[index] = id;
            counts[index] = count;
        }
        public boolean pumpWater(boolean simulate) {
            if (water < 1000) return false;
            if (!simulate) water -= 1000;
            return true;
        }
    }

    @ic2.port.assets.RequiresImport
    @Test void allEighteenLayoutsMatchTheLegacyClientCoordinateSurvey() throws IOException {
        Path path = PrivateReference.legacy("screens.tsv");
        var names = new HashSet<>(Machine.ids());
        names.addAll(List.of(INDUCTION,SOLID,BOTTLER));
        assertEquals(18,names.size());
        for (String row : Files.readAllLines(path)) {
            var values = row.split("\t");
            String id = values[0];
            if (!names.remove(id)) continue;
            var layout = MachineLayout.of(id);
            assertEquals(176,Integer.parseInt(values[2]),id);
            assertEquals(Integer.parseInt(values[3]),layout.height(),id);
            var positions = new ArrayList<String>();
            for (var cell : layout.cells()) positions.add(cell.x()+","+cell.y());
            for (int index=0; index<layout.armorSlots(); index++) positions.add((8+18*index)+",84");
            for (int index=0; index<36; index++) positions.add((layout.inventoryX()+18*(index%9))+","
                    +(layout.inventoryY()+18*(index/9)+(index>=27 ? 4 : 0)));
            var target = Arrays.stream(values[5].split(";")).map(s -> s.substring(0,s.lastIndexOf(','))).sorted().toList();
            assertEquals(Integer.parseInt(values[4]),positions.size(),id);
            assertEquals(target,positions.stream().sorted().toList(),id);
        }
        assertTrue(names.isEmpty(),names.toString());
    }

    @ic2.port.assets.RequiresImport
    @Test void obsoleteSlotsAreWithdrawOnlyAndNeverShiftClickTargets() {
        for (var id : List.of(MachineLayout.BLAST_RECOVERY,MachineLayout.COMPRESSOR_RECOVERY)) {
            var layout = MachineLayout.of(id);
            var last = layout.cells().subList(7,layout.cells().size());
            assertEquals(id.equals(MachineLayout.BLAST_RECOVERY) ? List.of(9,10) : List.of(6),
                    last.stream().map(MachineLayout.Cell::slot).toList());
            assertTrue(last.stream().allMatch(MachineLayout.Cell::output));
            assertTrue(layout.machineTargets().stream().noneMatch(index -> index >= 7));
        }
        for (var name : List.of(INDUCTION,SOLID,BOTTLER)) {
            var layout = MachineLayout.of(name);
            assertEquals(layout.cells().size(),layout.cells().stream().map(MachineLayout.Cell::slot).distinct().count());
            assertEquals(name.equals(INDUCTION) ? List.of(1,3) : List.of(1),layout.cells().stream()
                    .filter(MachineLayout.Cell::output).map(MachineLayout.Cell::slot).sorted().toList());
            assertTrue(layout.machineTargets().stream().noneMatch(i -> layout.cells().get(i).output()));
        }
    }

    @ic2.port.assets.RequiresImport
    @Test void compressorReturnsTheContainerInPlaceAndOnlyPumpsWithEmptyInput() {
        var m = new Machine("compressor");
        slots.set(0,"ic2:water_cell",2);
        slots.set(6,"minecraft:bucket",3);
        slots.water = 1000;
        m.restore(4,0,299);
        m.tick(slots);
        assertEquals(2,slots.count(0));
        assertEquals(4,m.energy());
        slots.set(0,"ic2:water_cell",1);
        m.restore(4,0,299);
        m.tick(slots);
        assertEquals("minecraft:snow_block",slots.item(1));
        assertEquals("ic2:fluid_cell",slots.item(0));
        assertEquals(1000,slots.water);
        assertEquals(3,slots.count(6));
        slots.set(0,AIR,0);
        m.tick(slots);
        assertEquals(1000,slots.water);
        slots.set(1,AIR,0);
        m.restore(2,0,299);
        m.tick(slots);
        assertEquals(0,slots.water);
        assertEquals("minecraft:snowball",slots.item(1));
        assertEquals(1,slots.count(1));
    }

    @ic2.port.assets.RequiresImport
    @Test void inductionCommitsBothOutputsAfterTheLastPaidTickAndRestoresPendingWork() {
        var m = new MachineProcessor(INDUCTION);
        slots.set(0,"minecraft:diamond_ore",1);
        slots.set(2,"minecraft:raw_gold",1);
        m.restore(16,9999,3667,"",0);
        assertTrue(m.tick(slots,false,false));
        assertEquals(4000,m.progress());
        assertEquals(15,m.comparator());
        assertEquals(0,m.energy());
        assertEquals(AIR,slots.item(1));
        var restored = new MachineProcessor(INDUCTION);
        restored.restore(m.energy(),m.heat(),m.progress(),"",0);
        restored.tick(slots,false,true);
        assertEquals(0,restored.progress());
        assertEquals(9996,restored.heat());
        assertEquals("minecraft:diamond",slots.item(1));
        assertEquals("minecraft:gold_ingot",slots.item(3));
        restored.tick(slots,false,false);
        assertEquals(1,slots.count(1));
        assertEquals(1,slots.count(3));
    }

    @ic2.port.assets.RequiresImport
    @Test void inductionPreheatsWithoutOreAndRejectsAnUnderfundedSmelt() {
        var m = new MachineProcessor(INDUCTION);
        m.restore(16,29,0,"",0);
        m.tick(slots,true,false);
        assertEquals(30,m.heat());
        slots.set(2,"minecraft:raw_gold",1);
        m.tick(slots,false,true);
        assertEquals(14,m.energy());
        assertEquals(0,m.progress());
        assertEquals(31,m.heat());
    }

    static List<Recipes.Recipe> solids() { return Recipes.all().stream().filter(MachineProcessor::solid).toList(); }

    @ic2.port.assets.RequiresImport
    @ParameterizedTest @MethodSource("solids")
    void solidCannerConsumesTheExactAmountsOnce(Recipes.Recipe r) {
        var m = new MachineProcessor(SOLID);
        slots.set(0,r.input().id(),r.input().count());
        slots.set(2,r.secondary().id(),r.secondary().count());
        assertTrue(accepts(SOLID,0,slots.item(0),slots.item(2),"",0));
        assertTrue(accepts(SOLID,2,slots.item(2),slots.item(0),"",0));
        m.restore(400,0,0,"",0);
        for (int i=0; i<200; i++) assertTrue(m.tick(slots,false,false));
        assertFalse(m.tick(slots,false,true));
        assertEquals(0,m.energy());
        assertEquals(AIR,slots.item(0));
        assertEquals(AIR,slots.item(2));
        assertEquals(r.outputs().getFirst().id(),slots.item(1));
        assertEquals(r.outputs().getFirst().count(),slots.count(1));
    }

    @ic2.port.assets.RequiresImport
    @Test void solidFiltersAndUpgradeSocketsMatchTheMachine() {
        assertEquals(22,solids().size());
        assertFalse(accepts(SOLID,2,"ic2:water_cell","ic2:cf_powder","",0));
        assertFalse(accepts(SOLID,0,"ic2:uranium_pellet",CAN,"",0));
        for (String name : List.of(INDUCTION,SOLID,BOTTLER)) {
            assertTrue(accepts(name,5,"ic2:advanced_pulling_upgrade","","",0));
            assertTrue(accepts(name,6,"ic2:advanced_ejector_upgrade","","",0));
            assertEquals(name.equals(BOTTLER),accepts(name,5,"ic2:fluid_ejector_upgrade","","",0));
            assertEquals(!name.equals(INDUCTION),accepts(name,7,"ic2:overclocker_upgrade","","",0));
            assertFalse(accepts(name,9,"ic2:ejector_upgrade","","",0));
        }
        var m = new MachineProcessor(SOLID);
        m.restore(400,0,100,"",0);
        slots.set(5,"ic2:overclocker_upgrade",1);
        slots.set(6,"ic2:energy_storage_upgrade",2);
        slots.set(7,"ic2:transformer_upgrade",1);
        m.configure(slots);
        assertEquals(140,m.duration());
        assertEquals(70,m.progress());
        assertEquals(2,m.tier());
        assertEquals(20820,m.capacity());
    }

    @Test void bottlerDrainsFirstThenFillsFromThatTankWithoutMixingFluids() {
        var m = new MachineProcessor(BOTTLER);
        slots.set(0,"minecraft:water_bucket",1);
        slots.set(2,"ic2:fluid_cell",1);
        m.restore(202,0,99,WATER,1000);
        assertTrue(m.tick(slots,false,false));
        assertEquals(2000,m.tank().amount());
        assertEquals("minecraft:bucket",slots.item(1));
        assertEquals(1,slots.count(2));
        assertFalse(m.tick(slots,false,true));
        assertEquals(200,m.energy());
        slots.set(1,AIR,0);
        for (int i=0; i<100; i++) assertTrue(m.tick(slots,false,true));
        assertEquals(1000,m.tank().amount());
        assertEquals("ic2:water_cell",slots.item(1));
        assertEquals(0,m.energy());
        assertEquals(0,m.tank().fill("minecraft:lava",500,false));
        assertFalse(accepts(BOTTLER,0,"ic2:lava_cell","",WATER,0));
    }
}
