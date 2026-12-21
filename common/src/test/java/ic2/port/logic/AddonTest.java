package ic2.port.logic;

import ic2.api.recipe.MachineRecipes;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

@ic2.port.assets.RequiresImport
class AddonTest {
    @Test void publicApiMatchesRuntimeAndRejectsDuplicates() {
        var api = MachineRecipes.get();
        var exposed = api.all();
        assertEquals(Recipes.all().size(),exposed.size());
        var recipe = exposed.stream().filter(r -> r.machine().equals("extractor") && r.input().id().equals("ic2:resin"))
                .findFirst().orElseThrow();
        assertEquals(new MachineRecipes.Stack("ic2:rubber",3),recipe.outputs().getFirst());
        assertThrows(IllegalArgumentException.class,()->api.register(recipe));
        assertEquals(exposed,api.all());
    }
    @Test void layoutHasNoOrphansOrOverlappingInventory() {
        for(var id : Machine.ids()) {
            var layout = MachineLayout.of(id);
            var seen = new java.util.HashSet<Integer>();
            for (var cell : layout.cells()) {
                assertTrue(cell.slot()>=0 && cell.slot()<MachineLayout.SIZE && seen.add(cell.slot()),id);
                assertTrue(cell.x() >= 0 && cell.x()+16<=176 && cell.y()>=0 && cell.y()+16<=layout.height()-82,id);
                for (var other : layout.cells()) if (other != cell)
                    assertTrue(Math.abs(cell.x()-other.x())>=16 || Math.abs(cell.y()-other.y())>=16,id);
            }
            var machine = new Machine(id);
            for(int slot : machine.outputSlots()) assertTrue(seen.contains(slot),id+" output "+slot);
            for(int slot : machine.inputSlots()) assertTrue(seen.contains(slot),id+" input "+slot);
        }
    }
}
