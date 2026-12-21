package ic2.port.rotors;

import java.io.IOException;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import static ic2.port.rotors.Rotor.*;
import static ic2.port.rotors.Rotor.Flow.*;
import static ic2.port.rotors.Rotor.Status.*;
import static org.junit.jupiter.api.Assertions.*;

final class RotorMotionTest {
    @Test void fixedIronBladesUseWindOrWatermillSpeedsAndRetainPhase() {
        var idle=RotorMotion.mill(0,0,0);
        assertEquals(IRON,idle.rotor());
        assertEquals(2,idle.diameter());
        var water=idle.updateMill(false,5,10);
        assertEquals(4f,water.speed());
        assertEquals(42f,water.angleAt(20,.5f));
        var powered=water.updateMill(true,0,20);
        assertEquals(40f,powered.angle());
        assertEquals(20f,powered.speed());
        assertSame(powered,powered.updateMill(true,24,21));
        var stopped=powered.updateMill(false,0,24);
        assertEquals(120f,stopped.angleAt(900,0));
        assertEquals(0f,RotorMotion.mill(1,Float.NaN,Float.POSITIVE_INFINITY).speed());
    }

    @Test void originalSizesWearAndMaterialLimits() {
        assertArrayEquals(new int[]{5, 7, 7, 9, 11}, java.util.Arrays.stream(Rotor.values()).mapToInt(r -> r.diameter).toArray());
        assertArrayEquals(new int[]{10800, 86400, 86400, 172800, 604800},
                java.util.Arrays.stream(Rotor.values()).mapToInt(r -> r.durability).toArray());
        assertFalse(WOOD.acceptsWater());
        for (Rotor rotor : Rotor.values()) {
            assertEquals(rotor != WOOD, rotor.acceptsWater());
            assertEquals(rotor.diameter, rotor.diameter(OCEAN));
            assertEquals(100, rotor.health(0));
            assertEquals(99, rotor.health(1));
            assertEquals(50, rotor.health(rotor.durability / 2));
            assertEquals(0, rotor.health(rotor.durability - 1));
        }
        assertEquals(5, IRON.diameter(RIVER));
        assertEquals(5, BRONZE.diameter(RIVER));
        assertEquals(6, STEEL.diameter(RIVER));
        assertEquals(8, CARBON.diameter(RIVER));
    }

    @Test void windAtThresholdGeneratesAndWearsBeforeTheBladesStartTurning() {
        for (Rotor rotor : Rotor.values()) {
            assertEquals(WEAK, rotor.windStatus(rotor.min - .01));
            assertEquals(0, rotor.wind(rotor.min - .01, 0, 1).wear());
            var atMin = rotor.wind(rotor.min, 0, 1);
            assertEquals(RUNNING, rotor.windStatus(atMin.strength()));
            assertTrue(atMin.ku() > 0);
            assertEquals(1, atMin.wear());
            assertEquals(0, rotor.rotation(WIND, atMin.strength(), false));
            assertEquals(1, rotor.wind(rotor.max, 0, 1).wear());
            assertEquals(4, rotor.wind(rotor.max + .01, 0, 1).wear());
            assertEquals(OVERLOADED, rotor.windStatus(rotor.max + .01));
            assertEquals(50, rotor.rotation(WIND, rotor.min + rotor.max, false));
            assertEquals(100, rotor.rotation(WIND, 1000, false));
        }
    }

    @Test void waterFollowsDirectionShoreAndTide() {
        assertTrue(RIVER.reverse(0, -1, false));
        assertTrue(RIVER.reverse(1, 0, false));
        assertFalse(RIVER.reverse(-1, 0, true));
        assertFalse(RIVER.reverse(0, 1, true));
        assertFalse(OCEAN.reverse(1, 0, false));
        assertTrue(OCEAN.reverse(0, 1, true));
        var river = IRON.water(RIVER, 0, 20, 0, 0, 1);
        assertEquals(-2f, IRON.rotation(RIVER, river.strength(), true));
        assertEquals(1, river.wear());
        var incoming = CARBON.water(OCEAN, 3000, 100, 0, 0, 1);
        var outgoing = CARBON.water(OCEAN, 9000, 100, 0, 0, 1);
        assertEquals(5f, CARBON.rotation(OCEAN, incoming.strength(), false));
        assertEquals(-5f, CARBON.rotation(OCEAN, outgoing.strength(), false));
        assertEquals(5f, CARBON.rotation(OCEAN, outgoing.strength(), true));
        assertEquals(incoming.ku(), outgoing.ku());
        var slack = CARBON.water(OCEAN, 6000, 100, 0, 0, 1);
        assertEquals(0, slack.ku());
        assertEquals(2, slack.wear());
    }

    @Test void joiningMidTurnReversalAndStoppingDoNotResetTheAngle() {
        long epoch = 8_000_000_000L;
        var spinning = RotorMotion.EMPTY.update(IRON, 7, 5, epoch);
        assertEquals(52.5f, spinning.angleAt(epoch + 10, .5f));
        assertSame(spinning, spinning.update(IRON, 7, 5, epoch + 5));
        var reversed = spinning.update(IRON, 7, -3, epoch + 40);
        assertEquals(200f, reversed.angleAt(epoch + 40, 0));
        assertEquals(192.5f, reversed.angleAt(epoch + 42, .5f));
        var joined = RotorMotion.restore(IRON, true, 7, reversed.tick(), reversed.angle(), reversed.speed());
        assertEquals(reversed.angleAt(epoch + 10500, .75f), joined.angleAt(epoch + 10500, .75f));
        var stopped = joined.update(IRON, 7, 0, epoch + 50);
        assertEquals(170f, stopped.angleAt(epoch + 5000, .9f));
        assertSame(RotorMotion.EMPTY, stopped.update(null, 0, 0, epoch + 5000));
    }

    @Test void aStaleSnapshotCannotRequestAnArbitraryMeshOrWaterWheel() {
        assertSame(RotorMotion.EMPTY, RotorMotion.restore(WOOD, true, 5, 0, 0, 1));
        var valid = RotorMotion.restore(STEEL, true, 6, 20, 15, -2);
        assertEquals(6, valid.diameter());
        var invalid = RotorMotion.restore(STEEL, false, 6, 20, Float.NaN, -2);
        assertEquals(9, invalid.diameter());
        assertEquals(0f, invalid.angle());
        assertEquals(0f, invalid.speed());
    }

    @EnabledIfEnvironmentVariable(named = "IC2_ORIGINAL_JAR", matches = ".+")
    @Test void fourBladesUseTheOriginalGuiAndAtlasSizes() throws IOException {
        assertEquals(4, RotorMotion.BLADES.size());
        for (Rotor rotor : Rotor.values())
            imageSize("entity/rotors/" + rotor.material() + "_rotor_model", 32, 256);
        imageSize("gui/guiwindkineticgenerator", 256, 256);
        imageSize("gui/guiwaterkineticgenerator", 256, 256);
    }
    private static void imageSize(String path, int width, int height) throws IOException {
        try (var raw = RotorMotionTest.class.getResourceAsStream("/assets/ic2/textures/" + path + ".png")) {
            assertNotNull(raw, path);
            var image = ImageIO.read(raw);
            assertEquals(width, image.getWidth(), path);
            assertEquals(height, image.getHeight(), path);
        }
    }
}
