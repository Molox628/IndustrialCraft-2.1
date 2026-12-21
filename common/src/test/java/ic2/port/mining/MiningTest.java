package ic2.port.mining;

import org.junit.jupiter.api.Test;
import static ic2.port.mining.Mining.*;
import static org.junit.jupiter.api.Assertions.*;

class MiningTest {
    @Test void originalDrillAndLiftCostsSurviveMidJobReload() {
        for (Job job : new Job[]{Job.DRILL, Job.DIAMOND, Job.IRIDIUM, Job.AIR, Job.WITHDRAW, Job.PUMP}) {
            Work work = new Work();
            work.select(job);
            int paid = 0;
            for (int tick = 0; tick < job.ticks; tick++) {
                assertFalse(work.advance(job.rate - 1));
                assertEquals(tick, work.progress());
                if (tick == job.ticks / 2) {
                    Work restored = new Work();
                    restored.restore(work.job(), work.progress());
                    work = restored;
                }
                assertTrue(work.advance(job.rate));
                paid += job.rate;
            }
            assertTrue(work.ready());
            assertFalse(work.advance(Integer.MAX_VALUE));
            int cost = paid + job.tool + job.lift(12);
            assertEquals(switch (job) {
                case DRILL -> 1274;
                case DIAMOND -> 1104;
                case IRIDIUM -> 4824;
                case AIR, WITHDRAW -> 60;
                case PUMP -> 20;
                default -> throw new AssertionError(job);
            }, cost);
            work.clear();
            assertFalse(work.ready());
        }
    }

    @Test void rejectsInvalidProgressAndChangesDrillWithoutReusingTime() {
        Work work = new Work();
        work.restore(Job.DRILL, 199);
        assertThrows(IllegalArgumentException.class, () -> work.restore(Job.DIAMOND, 51));
        assertThrows(IllegalArgumentException.class, () -> work.restore(Job.PUMP, -1));
        assertEquals(199, work.progress());
        work.select(Job.DIAMOND);
        assertEquals(0, work.progress());
        assertFalse(work.ready());
        assertEquals(Job.NONE, Job.drill("minecraft:diamond_pickaxe"));
        assertEquals(Job.IRIDIUM, Job.drill("ic2:iridium_drill"));
        assertThrows(IllegalArgumentException.class, () -> Job.DRILL.lift(-1));
    }

    @Test void customDrillResumesAtItsOwnRateAndStillPaysForDepth() {
        Work work = new Work();
        var plan = new DrillCycle("addon:tool", 7, 4);
        work.restore(Job.CUSTOM, 3, plan);
        assertFalse(work.advance(6));
        assertTrue(work.advance(7));
        assertTrue(work.ready());
        assertEquals(7, work.rate());
        assertEquals(4, work.ticks());
        assertEquals(24, work.job().lift(12));
        assertThrows(IllegalArgumentException.class, () -> work.restore(Job.CUSTOM, 1));
        assertThrows(IllegalArgumentException.class, () -> work.restore(Job.CUSTOM, 5, plan));
        assertThrows(IllegalArgumentException.class, () -> work.restore(Job.DRILL, 1, plan));
        assertThrows(IllegalArgumentException.class, () -> new DrillCycle("addon:tool", -1, 1));
        assertThrows(IllegalArgumentException.class, () -> new DrillCycle("addon:tool", 1, -1));
        work.select(Job.DIAMOND);
        assertNull(work.custom());
        assertEquals(0, work.progress());
        assertEquals(20, work.rate());
    }

    @Test void regularMinerCutsAContiguousPathForBothScannerRanges() {
        assertEquals(50, Scanner.OD.layerCost);
        assertEquals(250, Scanner.OV.layerCost);
        for (var scanner : new Scanner[]{Scanner.OD, Scanner.OV}) {
            for (int x = -scanner.radius; x <= scanner.radius; x++) {
                for (int z = -scanner.radius; z <= scanner.radius; z++) {
                    var path = approach(x, 37, z);
                    assertEquals(Math.abs(x) + Math.abs(z), path.size());
                    var previous = new Offset(0, 37, 0);
                    for (var step : path) {
                        assertEquals(1, Math.abs(step.x() - previous.x()) + Math.abs(step.z() - previous.z()));
                        assertEquals(37, step.depth());
                        previous = step;
                    }
                    assertEquals(new Offset(x, 37, z), previous);
                }
            }
        }
    }

    @Test void advancedScanCrossesBoundariesOneLayerAtATime() {
        assertEquals(new Offset(-16, 1, -16), Scanner.OD.at(0));
        assertEquals(new Offset(0, 1, 0), Scanner.OD.at(544));
        assertEquals(new Offset(16, 1, 16), Scanner.OD.at(1088));
        assertEquals(new Offset(-16, 2, -16), Scanner.OD.at(1089));
        assertEquals(new Offset(32, 1, 32), Scanner.OV.at(4224));
        assertEquals(new Offset(-32, 2, -32), Scanner.OV.at(4225));
        assertThrows(IllegalArgumentException.class, () -> Scanner.OD.at(-1));
        assertThrows(IllegalArgumentException.class, () -> Scanner.NONE.at(0));
    }

    @Test void pumpRejectsContaminationBoundsAndInvalidTankSaves() {
        PumpTank tank = new PumpTank();
        String water = "minecraft:water", lava = "minecraft:lava";
        tank.add(water, 7500);
        assertEquals(500, tank.room(water));
        assertEquals(0, tank.room(lava));
        assertEquals(0, tank.drain(lava, 1000, false));
        assertThrows(IllegalArgumentException.class, () -> tank.add(lava, 1));
        assertThrows(IllegalArgumentException.class, () -> tank.add(water, 501));
        assertEquals(1000, tank.drain(water, 1000, true));
        assertEquals(7500, tank.amount());
        var restored = new PumpTank();
        restored.restore(tank.fluid(), tank.amount());
        assertEquals(7500, restored.drain(water, Long.MAX_VALUE, false));
        assertEquals("", restored.fluid());
        restored.add(lava, 1000);
        assertThrows(IllegalArgumentException.class, () -> tank.restore("", 1000));
        assertThrows(IllegalArgumentException.class, () -> tank.restore(water, 0));
        assertThrows(IllegalArgumentException.class, () -> tank.restore(lava, 8001));
        assertEquals(7500, tank.amount());
    }
}
