package ic2.port.rotors;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class BarrelParityTest {
    @Test void compareOriginalPackagingDrainingAndPlacement() throws Exception {
        Path file=Path.of("tools/legacy/barrel.tsv");
        if (!Files.isRegularFile(file)) file=Path.of("..").resolve(file);
        var rows=Files.readAllLines(file);
        assertEquals(1073,rows.size());
        for (String row:rows.subList(1,rows.size())) {
            String[] c=row.split("\t");
            Barrel b=new Barrel();
            b.type=Integer.parseInt(c[0]);
            b.amount=Integer.parseInt(c[1]);
            b.wheat=Integer.parseInt(c[2]);
            b.hops=Integer.parseInt(c[3]);
            b.stage=Integer.parseInt(c[4]);
            b.age=Integer.parseInt(c[5]);
            int packed=b.pack();
            assertEquals(Integer.parseInt(c[6]),packed,row);
            Barrel restored=Barrel.unpack(packed);
            assertNotNull(restored,row);
            assertEquals(Integer.parseInt(c[9]),restored.age,row);
            assertEquals(Boolean.parseBoolean(c[10]),restored.opened,row);
            assertEquals(b.amount,restored.amount,row);
            var mug=b.pour();
            assertNotNull(mug,row);
            assertEquals(Integer.parseInt(c[7]),b.pack(),row);
            assertEquals(Integer.parseInt(c[8]),b.age,row);
            assertTrue(b.valid(),row);
        }
    }

    @Test void ageingAndChangingTheRecipe() {
        Barrel b=new Barrel();
        b.water(4);
        for (int stage=0;stage<=4;stage++) {
            b.age=Barrel.duration(stage)-2;
            b.tick();
            assertEquals(stage,b.stage);
            b.tick();
            assertEquals(stage+1,b.stage);
            assertEquals(0,b.age);
        }
        b=new Barrel();
        b.water(1);
        b.stage=1;
        assertEquals(1,b.add("ic2:hops",1,()->true));
        assertEquals(0,b.stage);
        b.stage=2;
        assertEquals(1,b.add("minecraft:wheat",1,()->false));
        assertEquals(2,b.stage);
        b.add("ic2:hops",1,()->true);
        assertEquals(5,b.stage);
        assertNotNull(b.pour());
        assertNull(b.pour());
        assertEquals(0,b.pack());
    }

    @Test void rejectCorruptRecipesAndOutOfRangeCounts() {
        for (int value:new int[]{-1,3,4,65536,1|(7<<7),1|(7<<10),1|(6<<13),2|(101<<7)})
            assertNull(Barrel.unpack(value));
        Barrel b=Barrel.unpack(0);
        assertEquals(32,b.waterRoom());
        assertThrows(IllegalArgumentException.class,()->b.water(33));
        b.add("minecraft:sugar_cane",1,new Random(0));
        b.age=600;
        assertEquals(1,b.add("minecraft:sugar_cane",1,new Random(0)));
        b.tick();
        assertEquals(0,b.add("minecraft:sugar_cane",1,new Random(0)));
        b.age=Integer.MAX_VALUE;
        b.tick();
        assertEquals(100,b.pour().progress());
        assertTrue(b.valid());
    }
}
