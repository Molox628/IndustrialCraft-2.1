package ic2.port.logic;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

final class MachineExperienceTest {
    private static final class Slots implements Machine.Slots {
        private final String[] names = new String[11];
        private final int[] counts = new int[11];
        Slots() { Arrays.fill(names,"minecraft:air"); }
        public String item(int slot) { return names[slot]; }
        public int count(int slot) { return counts[slot]; }
        public void set(int slot,String item,int amount) { names[slot] = item; counts[slot] = amount; }
    }

    @ic2.port.assets.RequiresImport
    @ParameterizedTest
    @ValueSource(strings={"electric_furnace","iron_furnace"})
    void wholeExperienceIsClaimedOnlyOnceAndFractionSurvivesReload(String machine) {
        var slots = new Slots();
        slots.set(0,"minecraft:potato",3);
        var furnace = new Machine(machine);
        boolean electric = machine.equals("electric_furnace");
        for (int i=0; i<3; i++) {
            furnace.restore(electric ? 3 : 0,electric ? 0 : 1,furnace.duration()-1);
            furnace.tick(slots);
            assertEquals(i+1,slots.count(1));
            assertEquals((double).35f*(i+1),furnace.experience());
        }
        var afterReload = new Machine(machine);
        afterReload.restoreExperience(furnace.experience());
        assertEquals(1,afterReload.collectExperience());
        assertEquals(0,afterReload.collectExperience());
        assertEquals(3*(double).35f-1,afterReload.experience());
        assertEquals(3,slots.count(1));
        assertEquals("minecraft:baked_potato",slots.item(1));
    }

    @ic2.port.assets.RequiresImport
    @Test void blockedFurnaceAndPowerCutsDoNotPayExperience() {
        var furnace = new Machine("electric_furnace");
        var slots = new Slots();
        slots.set(0,"minecraft:diamond_ore",1);
        slots.set(1,"minecraft:diamond",64);
        furnace.restore(3,0,99);
        furnace.tick(slots);
        assertEquals(0,furnace.collectExperience());
        assertEquals(3,furnace.energy());
        slots.set(1,"minecraft:diamond",63);
        furnace.restore(2,0,99);
        furnace.tick(slots);
        assertEquals(0,furnace.collectExperience());
        assertEquals(99,furnace.progress());
        furnace.insertEu(1);
        furnace.tick(slots);
        assertEquals(1,furnace.collectExperience());
        assertEquals(0,furnace.collectExperience());
        assertEquals(64,slots.count(1));
    }

    @ic2.port.assets.RequiresImport
    @Test void eachCompletedOverclockedOperationPaysOnce() {
        var furnace = new Machine("electric_furnace");
        var slots = new Slots();
        slots.set(7,"ic2:overclocker_upgrade",17);
        slots.set(0,"minecraft:diamond_ore",5);
        slots.set(1,"minecraft:diamond",61);
        furnace.configure(slots);
        furnace.insertEu(furnace.capacity());
        furnace.tick(slots);
        assertEquals(64,slots.count(1));
        assertEquals(2,slots.count(0));
        assertEquals(3,furnace.collectExperience());
        assertEquals(0,furnace.collectExperience());
    }

    @ic2.port.assets.RequiresImport
    @Test void everySmeltingProductHasAKnownLegacyRate() {
        var zero = Set.of("ic2:bronze_ingot","ic2:silver_ingot","ic2:coal_dust","ic2:crystal_memory");
        for (var recipe : Recipes.all()) if (recipe.machine().equals("electric_furnace")) {
            var id = recipe.outputs().getFirst().id();
            assertEquals(zero.contains(id),MachineExperience.perItem(id) == 0,id);
        }
        assertEquals(.3f,MachineExperience.perItem("ic2:rubber"));
        assertEquals(.5f,MachineExperience.perItem("ic2:lead_ingot"));
        assertEquals(.7f,MachineExperience.perItem("minecraft:iron_ingot"));
        assertEquals(.1f,MachineExperience.perItem("minecraft:cracked_stone_bricks"));
    }

    @Test void invalidBalancesAreRejectedAndOtherMachinesCannotPay() {
        var furnace = new Machine("electric_furnace");
        for (double balance : List.of(-0.01,Double.NaN,Double.POSITIVE_INFINITY,Double.MAX_VALUE))
            assertThrows(IllegalArgumentException.class, () -> furnace.restoreExperience(balance));
        var machine = new Machine("canner");
        assertThrows(IllegalStateException.class, () -> machine.restoreExperience(1));
        assertEquals(0,machine.collectExperience());
    }

    @ic2.port.assets.RequiresImport
    @Test void bothGuidefsDescribeTheSameExperienceButton() {
        for (String machine : List.of("electric_furnace","iron_furnace")) {
            var buttons = MachineLayout.of(machine).widgets().stream()
                    .filter(w -> w.type().equals("button") && w.event().equals("0")).toList();
            assertEquals(1,buttons.size());
            var xp = buttons.getFirst();
            assertEquals(6,xp.x());
            assertEquals(50,xp.y());
            assertEquals(20,xp.width());
            assertEquals(20,xp.height());
        }
    }
}
