package ic2.port.generation;

import ic2.port.PrivateReference;
import ic2.port.steam.Boiler;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

@ic2.port.assets.RequiresImport
final class GeneratorLayoutTest {
    @Test void everySlotMatchesLegacyContainerOrderAndGeometry() throws Exception {
        Path source = PrivateReference.legacy("screens.tsv");
        var missing=new HashSet<>(GeneratorLayout.all().keySet());
        assertEquals(19,missing.size());
        for (String line:Files.readAllLines(source)) {
            var row=line.split("\t",-1);
            String name=row[0];
            if (!missing.remove(name)) continue;
            var layout=GeneratorLayout.of(name);
            assertEquals(176,Integer.parseInt(row[2]),name);
            assertEquals(Integer.parseInt(row[3]),layout.height(),name);
            var grid=new ArrayList<String>();
            if (layout.playerInventory()) for (int i=0;i<36;i++)
                grid.add((8+i%9*18)+","+(layout.height()-82+18*(i/9)+(i>=27?4:0))+",Slot");
            var coordinates=new ArrayList<String>();
            if (layout.playerFirst()) coordinates.addAll(grid);
            for (var cell:layout.cells()) {
                assertTrue(cell.index()>=0 && cell.index()<(name.equals("electric_kinetic_generator")?18:9),name);
                coordinates.add(cell.x()+","+cell.y()+",SlotInvSlot");
            }
            if (!layout.playerFirst()) coordinates.addAll(grid);
            assertEquals(layout.cells().size(),Integer.bitCount(layout.mask()),name);
            assertEquals(Integer.parseInt(row[4]),coordinates.size(),name);
            assertEquals(row[5],String.join(";",coordinates),name);
        }
        assertTrue(missing.isEmpty(),missing.toString());
    }

    @Test void everyLimitAndInventoryIndexMatchTheCapturedExperimentalSlots() throws Exception {
        var source = PrivateReference.legacy("slot-rules.tsv");
        var seen=new HashSet<String>();
        for (String line:Files.readAllLines(source)) {
            var row=line.split("\t",-1);
            var layout=GeneratorLayout.all().get(row[0]);
            if (layout==null) continue;
            int i=Integer.parseInt(row[1])-(layout.playerFirst()?36:0);
            var slot=layout.cells().get(i);
            assertTrue(seen.add(row[0]+"/"+i),line);
            assertEquals(Integer.parseInt(row[2]),slot.x(),line);
            assertEquals(Integer.parseInt(row[3]),slot.y(),line);
            assertEquals(Integer.parseInt(row[7]),slot.maxCount(),line);
        }
        assertEquals(GeneratorLayout.all().values().stream().mapToInt(layout->layout.cells().size()).sum(),seen.size());
    }

    @Test void boilerButtonsAreDisjointAndClamped() {
        var buttons=GeneratorLayout.CONTROLS;
        assertEquals(14,buttons.size());
        var pixels=new HashSet<Integer>();
        var boiler=new Boiler();
        for (var button:buttons) {
            for (int dx=0;dx<9;dx++) for (int dy=0;dy<9;dy++)
                assertTrue(pixels.add(button.x()+dx+176*(button.y()+dy)));
            int change=button.change();
            assertEquals(button.y()< (button.pressure()?35:172),change>0);
            if (button.pressure()) {
                assertEquals((int)Math.pow(10,2-(button.x()-23)/10),Math.abs(change));
                boiler.pressure(change*1001);
                assertEquals(change>0 ? 300 : 0,boiler.pressure());
            } else {
                assertEquals((int)Math.pow(10,3-(button.x()-92)/10),Math.abs(change));
                boiler.flow(change*1001);
                assertEquals(change>0 ? 1000 : 0,boiler.flow());
            }
        }
    }

    @Test void informationBadgeTracksTheOriginalUpgradeSlots() throws Exception {
        Path table = PrivateReference.legacy("slot-rules.tsv");
        var catalog=ic2.port.catalog.CreativeCatalog.STACKS;
        var panels=new HashSet<String>();
        int slots=0;
        for (String row:Files.readAllLines(table)) {
            String[] r=row.split("\t",-1);
            var layout=GeneratorLayout.all().get(r[0]);
            if (layout==null) continue;
            int index=Integer.parseInt(r[1])-(layout.playerFirst()?36:0);
            var cell=layout.cells().get(index);
            boolean upgrades=!r[8].isBlank() && java.util.Arrays.stream(r[8].split(","))
                    .allMatch(id->catalog.get(Integer.parseInt(id)).id().endsWith("_upgrade"));
            assertEquals(upgrades,cell.role().equals("upgrade"),row);
            if (upgrades) {
                panels.add(r[0]);
                slots++;
            }
        }
        assertEquals(9,slots);
        assertEquals(java.util.Set.of("solar_distiller","steam_kinetic_generator","condenser",
                "stirling_kinetic_generator","fermenter"),panels);
    }

    @Test void slotsHaveFiniteLimitsAndOnePhysicalLocation() {
        for (var layout:GeneratorLayout.all().values()) {
            for (var slot:layout.cells()) {
                assertTrue(List.of(1,64).contains(slot.maxCount()));
                assertTrue(slot.x()>=0 && slot.x()+16<=176);
                assertTrue(slot.y()>=0 && slot.y()+16<=layout.playerY());
            }
        }
        assertEquals(0,GeneratorLayout.of("steam_generator").mask());
        assertThrows(IllegalArgumentException.class,()->GeneratorLayout.of("creative_generator"));
    }
}
