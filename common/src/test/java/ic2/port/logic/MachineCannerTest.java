package ic2.port.logic;

import ic2.port.transport.Reservoir;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static ic2.port.logic.MachineCanner.*;
import static org.junit.jupiter.api.Assertions.*;

final class MachineCannerTest {
    private static final String AIR = "minecraft:air", WATER = "minecraft:water", COOLANT = "ic2:coolant";
    private static final String CELL = "ic2:fluid_cell", WATER_CELL = "ic2:water_cell", LAPIS = "ic2:lapis_dust";
    private final Machine machine = new Machine("canner");
    private final MachineCanner tanks = machine.canner();
    private final Slots slots = new Slots();

    private static class Slots implements Machine.Slots {
        private final String[] names = new String[11];
        private final int[] counts = new int[11];
        private int portable = -1, finalLevel = -1;

        Slots() { Arrays.fill(names,AIR); }
        @Override public String item(int slot) { return names[slot]; }
        @Override public int count(int slot) { return counts[slot]; }
        @Override public int portableAmount(int slot) { return portable; }
        @Override public void updatePortable(int slot, int amount, boolean toOutput) {
            if (toOutput) {
                assertEquals(0,count(1));
                set(1,item(2),1);
                set(2,AIR,0);
                portable = -1;
                finalLevel = amount;
            } else portable = amount;
        }
        @Override public void set(int slot, String id, int count) {
            assertTrue(count >= 0 && count <= maxStack(id));
            assertEquals(id.equals(AIR),count == 0);
            names[slot] = id;
            counts[slot] = count;
        }
        String snapshot() {
            return Arrays.toString(names) + Arrays.toString(counts) + portable + "/" + finalLevel;
        }
    }

    private void finish(boolean succeeds) {
        String before = snapshot();
        machine.restore(4,0,199);
        machine.tick(slots);
        assertEquals(0,machine.progress());
        assertEquals(succeeds ? 0 : 4,machine.energy());
        if (!succeeds) assertEquals(before,snapshot());
    }

    private String snapshot() {
        return slots.snapshot() + tanks.inputId() + tanks.inputAmount() + tanks.fluidId() + tanks.outputAmount();
    }

    static List<String> containers() { return FluidContainers.CELLS.keySet().stream().sorted().toList(); }

    @ParameterizedTest(name = "{0}")
    @MethodSource("containers")
    void roundTripEveryCellAndBucket(String id) {
        String fluid = FluidContainers.CELLS.get(id);
        String empty = id.endsWith("_bucket") ? "minecraft:bucket" : CELL;
        assertEquals(fluid,fluidName(fluidCode(fluid)));
        assertTrue(machine.cannerEvent(EMPTY));
        assertTrue(machine.accepts(2,id));
        assertFalse(machine.accepts(2,empty));
        assertFalse(machine.accepts(0,LAPIS));
        slots.set(2,id,1);
        finish(true);
        assertEquals(empty,slots.item(1));
        assertEquals(0,slots.count(2));
        assertEquals(fluid,tanks.fluidId());
        assertEquals(1000,tanks.outputAmount());
        assertTrue(machine.cannerEvent(SWAP));
        assertEquals(fluid,tanks.inputId());
        assertEquals(0,tanks.outputAmount());
        assertTrue(machine.cannerEvent(FILL));
        assertTrue(machine.accepts(2,empty));
        assertFalse(machine.accepts(2,id));
        slots.set(1,AIR,0);
        slots.set(2,empty,1);
        finish(true);
        assertEquals(id,slots.item(1));
        assertEquals(0,slots.count(2));
        assertEquals(0,tanks.inputAmount());
        assertEquals("",tanks.inputId());
    }

    static List<Enrichment> originalEnrichments() {
        return List.of(new Enrichment(WATER,1000,"ic2:milk_dust",1,"ic2:milk"),
                new Enrichment(WATER,1000,"ic2:cf_powder",1,"ic2:construction_foam"),
                new Enrichment(WATER,1000,LAPIS,8,COOLANT),
                new Enrichment("ic2:distilled_water",1000,LAPIS,1,COOLANT),
                new Enrichment(WATER,1000,"ic2:bio_chaff",1,"ic2:biomass"),
                new Enrichment(WATER,6000,"minecraft:stick",1,"ic2:hot_water"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("originalEnrichments")
    void enrichUsesAFreeContainerFirstThenTheOutlet(Enrichment recipe) {
        machine.cannerEvent(ENRICH);
        assertTrue(machine.accepts(0,recipe.additive()));
        slots.set(0,recipe.additive(),recipe.count()*2);
        tanks.fill(recipe.input(),recipe.inputAmount()-1,false);
        finish(false);
        tanks.fill(recipe.input(),1,false);
        slots.set(2,CELL,1);
        finish(true);
        assertEquals(FluidContainers.fill(CELL,recipe.product()),slots.item(1));
        assertEquals(recipe.count(),slots.count(0));
        assertEquals(0,tanks.outputAmount());
        assertEquals(0,tanks.inputAmount());
        slots.set(2,CELL,1);
        slots.set(1,"minecraft:stone",1);
        tanks.fill(recipe.input(),recipe.inputAmount(),false);
        finish(true);
        assertEquals(recipe.product(),tanks.fluidId());
        assertEquals(1000,tanks.outputAmount());
        assertEquals("minecraft:stone",slots.item(1));
        assertEquals(1,slots.count(2));
        assertEquals(0,slots.count(0));
        assertEquals(0,tanks.inputAmount());
    }

    @Test void noPartialDebitOrMixedTanks() {
        machine.cannerEvent(ENRICH);
        slots.set(0,LAPIS,7);
        tanks.restore(WATER,1000,"",0);
        finish(false);
        slots.set(0,LAPIS,8);
        tanks.restore(WATER,1000,COOLANT,7001);
        finish(false);
        tanks.restore(WATER,1000,WATER,1);
        finish(false);
        slots.set(2,CELL,1);
        // All product can go into the cell even if the tank contains another fluid.
        finish(true);
        assertEquals("ic2:coolant_cell",slots.item(1));
        assertEquals(1,tanks.outputAmount());
        assertEquals(WATER,tanks.fluidId());
        machine.cannerEvent(EMPTY);
        slots.set(1,AIR,0);
        slots.set(2,WATER_CELL,1);
        tanks.restore(WATER,999,WATER,7001);
        finish(false);
        tanks.restore(COOLANT,999,WATER,7000);
        finish(false);
        tanks.restore(WATER,999,WATER,7000);
        slots.set(1,CELL,64);
        finish(false);
        slots.set(1,CELL,63);
        finish(true);
        assertEquals(64,slots.count(1));
        assertEquals(8000,tanks.outputAmount());
        assertEquals(999,tanks.inputAmount());
        machine.cannerEvent(FILL);
        slots.set(1,AIR,0);
        slots.set(2,CELL,1);
        finish(false);
    }

    @Test void energyPauseSwapAndWrongButtonAreSafe() {
        machine.cannerEvent(FILL);
        tanks.restore(WATER,1000,COOLANT,2000);
        slots.set(2,CELL,2);
        machine.restore(796,0,0);
        for (int i=0; i<300; i++) machine.tick(slots);
        assertEquals(199,machine.progress());
        assertEquals(0,machine.energy());
        assertFalse(machine.cannerEvent(SWAP));
        assertFalse(machine.cannerEvent(FILL));
        assertFalse(machine.cannerEvent(4));
        assertFalse(machine.cannerEvent(-1));
        assertFalse(machine.cannerEvent(256));
        assertEquals(199,machine.progress());
        machine.insertEu(4);
        machine.tick(slots);
        assertEquals(1,slots.count(2));
        assertEquals(WATER_CELL,slots.item(1));
        assertEquals(0,tanks.inputAmount());
        assertEquals(2000,tanks.outputAmount());
        assertTrue(machine.cannerEvent(SWAP));
        machine.restore(4,0,199);
        machine.cannerEvent(ENRICH);
        assertEquals(0,machine.progress());
        assertEquals(4,machine.energy());
        assertEquals(COOLANT,tanks.inputId());
    }

    @Test void fluidPortSimulationAndRestoreAreAtomic() {
        var feeder = new Reservoir(10000);
        feeder.fill(WATER,10000,false);
        assertEquals(8000,tanks.fill(WATER,Long.MAX_VALUE,true));
        assertEquals("",tanks.inputId());
        assertEquals(8000,Reservoir.transfer(feeder,tanks,10000));
        assertEquals(0,tanks.drain(WATER,1000,false));
        assertEquals(0,tanks.fill(COOLANT,1000,false));
        assertEquals(0,tanks.fill("",1000,false));
        assertEquals(0,tanks.fill(WATER,-1,false));
        assertTrue(machine.cannerEvent(SWAP));
        assertEquals(8000,tanks.drain(WATER,Long.MAX_VALUE,true));
        assertEquals(8000,Reservoir.transfer(tanks,feeder,9000));
        assertEquals(10000,feeder.amount());
        tanks.restore(COOLANT,1111,WATER,2222);
        String before = snapshot();
        assertThrows(IllegalArgumentException.class, () -> tanks.restore(WATER,3333,"",1));
        assertThrows(IllegalArgumentException.class, () -> tanks.restore(COOLANT,-1,WATER,1));
        assertThrows(IllegalArgumentException.class, () -> tanks.restore(COOLANT,0,WATER,8001));
        assertThrows(IllegalArgumentException.class, () -> tanks.restore("x",5,WATER,2));
        assertThrows(IllegalArgumentException.class, () -> machine.restoreExtras(4,0,0));
        assertEquals(before,snapshot());
    }

    @Test void portableContainerFillsInPlaceUntilFull() {
        machine.cannerEvent(FILL);
        slots.set(2,"ic2:jetpack",1);
        slots.portable = 20000;
        tanks.restore("ic2:biogas",8000,"",0);
        finish(true);
        assertEquals(28000,slots.portable);
        assertEquals(0,slots.count(1));
        tanks.fill("ic2:biogas",8000,false);
        slots.set(1,CELL,1);
        finish(false);
        slots.set(1,AIR,0);
        finish(true);
        assertEquals("ic2:jetpack",slots.item(1));
        assertEquals(30000,slots.finalLevel);
        assertEquals(6000,tanks.inputAmount());
        machine.cannerEvent(EMPTY);
        slots.set(1,AIR,0);
        slots.set(2,"ic2:jetpack",1);
        slots.portable = 8001;
        finish(false);
        slots.portable = 219;
        finish(true);
        assertEquals(0,slots.finalLevel);
        assertEquals("ic2:biogas",tanks.fluidId());
        assertEquals(219,tanks.outputAmount());
    }

    @Test void partialPackEnrichmentRoutesOnlyExcessIntoOutlet() {
        machine.cannerEvent(ENRICH);
        slots.set(0,"ic2:cf_powder",1);
        slots.set(2,"ic2:cf_pack",1);
        slots.portable = 79435;
        tanks.restore(WATER,1000,"ic2:construction_foam",7566);
        finish(false);
        tanks.restore(WATER,1000,"ic2:construction_foam",7565);
        finish(true);
        assertEquals(80000,slots.finalLevel);
        assertEquals(8000,tanks.outputAmount());
    }

    @Test void upgradesCannotRepeatAnInvalidatedOperation() {
        slots.set(7,"ic2:overclocker_upgrade",17);
        slots.set(2,CELL,3);
        machine.configure(slots);
        machine.cannerEvent(FILL);
        tanks.restore(WATER,1000,"",0);
        machine.insertEu(machine.capacity());
        machine.tick(slots);
        assertEquals(1,machine.duration());
        assertEquals(2,slots.count(2));
        assertEquals(1,slots.count(1));
        assertEquals(0,tanks.inputAmount());
    }
}
