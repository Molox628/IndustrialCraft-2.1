package ic2.port.catalog;

import ic2.port.crops.Crop;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CreativeCatalogTest {
    @Test void clientCatalogRetainsDistinctVariants() {
        var entries=CreativeCatalog.STACKS;
        assertEquals(628,entries.size());
        assertEquals(628,entries.stream().distinct().count());
        assertEquals("ic2:itnt",entries.getFirst().id());
        assertEquals("ic2:coke",entries.getLast().id());
        assertTrue(entries.stream().noneMatch(e->e.id().equals("ic2:debug_item")));
        assertEquals(35,entries.stream().filter(e->e.kind().equals("charge")).count());
        assertEquals(8,entries.stream().filter(e->e.kind().equals("energy")).count());
        assertEquals(16,entries.stream().filter(e->e.kind().equals("wall")).count());
        assertEquals(3,entries.stream().filter(e->e.kind().equals("tank")).count());
        assertTrue(entries.contains(new CreativeCatalog.Entry("ic2:legacy_uranium_pellet","","")));
        assertTrue(entries.contains(new CreativeCatalog.Entry("ic2:uranium_pellet","","")));
    }
    @Test void everyCropHasOneScannedStack() {
        assertEquals(Arrays.stream(Crop.values()).map(Crop::id).collect(Collectors.toSet()),
                CreativeCatalog.STACKS.stream().filter(e->e.kind().equals("seed"))
                    .map(CreativeCatalog.Entry::value).collect(Collectors.toSet()));
    }
    @Test void halloweenUsesTheOriginalDateAndIconCounterBoundaries() {
        for (int day=1028; day<=1103; day++) {
            if (day>1031 && day<1101) continue;
            assertEquals(day>1029 && day<1102,CreativeCatalog.seasonal(LocalDate.of(2026,day/100,day%100)));
        }
        assertEquals("ic2:mining_laser",CreativeCatalog.icon(2499));
        assertEquals("minecraft:zombie_head",CreativeCatalog.icon(2500));
        assertEquals("minecraft:zombie_head",CreativeCatalog.icon(2999));
        assertEquals("minecraft:skeleton_skull",CreativeCatalog.icon(3000));
        assertEquals("minecraft:skeleton_skull",CreativeCatalog.icon(4499));
        assertEquals("ic2:nano_chestplate",CreativeCatalog.icon(4500));
        assertEquals("ic2:nano_chestplate",CreativeCatalog.icon(4999));
        assertEquals("ic2:mining_laser",CreativeCatalog.icon(5000));
    }
}
