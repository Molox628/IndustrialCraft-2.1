package ic2.port.energy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BlockRatingTest {
    @Test void everyDefaultMachineAndStorageTierMatchesTheLegacyTooltip() throws Exception {
        Path table=Path.of("tools/legacy/tooltip-ratings.tsv");
        var rows=Files.readAllLines(Files.exists(table) ? table : Path.of("..").resolve(table));
        assertEquals(115,rows.size());
        int rated=0;
        for (String line : rows.subList(1,rows.size())) {
            String[] fields=line.split("\t");
            String name=fields[1].substring("ic2:".length());
            int tier=BlockRating.tier(name);
            // PowerItem.batBox uses the chargepad rating with the standard machine menu.
            if (name.equals("batbox")) {
                assertEquals(0,tier);
                tier=StorageLayout.CHARGEPAD_BATBOX.tier;
            }
            for (var layout:StorageLayout.values()) {
                if (!layout.name().toLowerCase(Locale.ROOT).equals(name)) continue;
                assertEquals(0,tier,"Avoid duplicate tooltip "+name);
                tier=layout.transformer ? 0 : layout.tier;
            }
            if (tier>0) rated++;
            assertEquals(Integer.parseInt(fields[2]),tier,line);
        }
        assertEquals(58,rated);
        assertEquals(0,BlockRating.tier("not_a_machine"));
    }
}
