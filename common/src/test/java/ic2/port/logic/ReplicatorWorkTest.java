package ic2.port.logic;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReplicatorWorkTest {
    // Original UuGraph values in tools/legacy/crafting-prices.tsv.
    @Test void iridiumFinishesOnThe1200thPaidTick() {
        var work = new ReplicatorWork();
        int tank = 120;
        for (int tick=1; tick<=1200; tick++) {
            var step = work.advance(12000, 0, tank);
            assertNotNull(step);
            assertEquals(tick == 1200, step.finished(), "tick " + tick);
            tank -= step.drain();
        }
        assertEquals(0, tank);
        assertEquals(0, work.processed());
        assertEquals(0, work.surplus(), 1e-10);
    }

    @Test void twoConsecutiveCopiesMatchForgeIncludingReloadAndPrepaidCredit() throws Exception {
        var file = java.nio.file.Path.of("tools", "legacy", "replicator.tsv");
        if (!java.nio.file.Files.exists(file)) file = java.nio.file.Path.of("..").resolve(file);
        var lines = java.nio.file.Files.readAllLines(file);
        assertEquals(9, lines.size());
        var work = new ReplicatorWork();
        for (String row : lines.subList(1, lines.size())) {
            var fields = row.split("\t");
            int speed = Integer.parseInt(fields[0]);
            int ticks = Integer.parseInt(fields[2]);
            int tank = Integer.parseInt(fields[3]);
            if (fields[1].equals("1")) work = new ReplicatorWork();
            for (int i=1; i<=ticks; i++) {
                // Simulate loading midway and just before paying the last amount.
                if (i == 1 || i == ticks/2 || i == ticks) {
                    var saved = work;
                    work = new ReplicatorWork();
                    work.load(saved.processed(), saved.surplus(), saved.progressBuckets(), saved.creditBuckets());
                    assertFalse(work.migrating());
                }
                if (speed==1 && i==ticks-1) {
                    double previous = work.progressBuckets();
                    double credit = work.creditBuckets();
                    assertNull(work.advance(12000,speed,0));
                    assertEquals(previous,work.progressBuckets());
                    assertEquals(credit,work.creditBuckets());
                }
                var step = work.advance(12000,speed,tank);
                assertNotNull(step,row);
                assertEquals(i==ticks,step.finished(),row);
                tank -= step.drain();
            }
            assertEquals(0,tank,row);
            assertEquals(0,work.processed(),row);
            assertEquals(Double.parseDouble(fields[4]),work.creditBuckets(),row);
        }
    }

    @Test void diamondCarriesFractionIntoTheNextItem() {
        var work = new ReplicatorWork();
        int tank = 25;
        for (int i=1; i<=242; i++) {
            var step = work.advance(2410.159310182532, 0, tank);
            assertNotNull(step);
            assertEquals(i == 242, step.finished());
            tank -= step.drain();
        }
        assertEquals(0, tank);
        assertEquals(0.89840689817468, work.surplus(), 1e-10);
        var saved = new ReplicatorWork();
        saved.load(work.processed(), work.surplus());
        assertEquals(new ReplicatorWork.Step(0, false), saved.advance(1333, 1, 0));
        assertEquals(0.1 / 0.7, saved.processed(), 1e-12);
        saved.reset();
        assertEquals(0, saved.processed());
        assertEquals(work.surplus() - 0.1 / 0.7, saved.surplus(), 1e-12);
    }

    @Test void resumeOldMillibucketsAndKeepCreditWhenTankIsTooLow() {
        var work = new ReplicatorWork();
        work.load(119.89999999999746, 0.1);
        assertEquals(new ReplicatorWork.Step(0, true), work.advance(12000, 0, 0));
        assertEquals(0, work.processed());
        assertEquals(0, work.surplus(), 1e-10);
        work.load(119.89999999999746, 0.05);
        assertNull(work.advance(12000, 0, 0));
        assertEquals(119.9, work.processed(), 1e-10);
        assertEquals(0.05, work.surplus());
        assertEquals(new ReplicatorWork.Step(1, true), work.advance(12000, 0, 1));
        assertEquals(0.95, work.surplus(), 1e-10);
    }

    @Test void finishOnlyThePaid1200TickSaveFromVersion11Once() {
        // Measured directly by tools/matter_upgrade.py on both 26.4.11 servers.
        String ore = "ic2:iridium_ore";
        double done = 119.99999999999746;
        double credit = 2.656208586415687E-14;
        var work = new ReplicatorWork();
        work.load(done,credit,-1,-1);
        assertFalse(work.releasePaidCopy("minecraft:diamond",12000,0));
        assertFalse(work.releasePaidCopy(ore,12001,0));
        assertFalse(work.releasePaidCopy(ore,12000,1));
        assertTrue(work.releasePaidCopy(ore,12000,0));
        assertFalse(work.releasePaidCopy(ore,12000,0));
        assertNull(work.advance(12000,0,0));
        assertEquals(0,work.processed());
        assertEquals(0,work.surplus());
        work.load(Math.nextDown(done),credit,-1,-1);
        assertFalse(work.releasePaidCopy(ore,12000,0));
        assertNull(work.advance(12000,0,0));
        work.load(done,0,-1,-1);
        assertFalse(work.releasePaidCopy(ore,12000,0));
        work.load(done,credit,done/1000,credit/1000);
        assertFalse(work.releasePaidCopy(ore,12000,0));
        assertNull(work.advance(12000,0,0));
    }

    @Test void unobtainablePatternsAndInvalidSavesGiveNoOutput() {
        var work = new ReplicatorWork();
        work.load(Double.NaN, Double.POSITIVE_INFINITY);
        assertEquals(0, work.processed());
        assertEquals(0, work.surplus());
        assertNull(work.advance(Double.POSITIVE_INFINITY, 0, 16000));
        assertNull(work.advance(0, 0, 16000));
        assertNull(work.advance(Double.MIN_VALUE, 0, 0));
        assertNull(work.advance(1e-10, 0, 0));
        assertNull(work.advance(1, 0, 0));
        assertEquals(new ReplicatorWork.Step(1, true), work.advance(1, 0, 1));
    }
}
