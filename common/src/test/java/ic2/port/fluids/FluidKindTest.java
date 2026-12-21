package ic2.port.fluids;

import ic2.port.logic.FluidContainers;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import static ic2.port.fluids.FluidKind.*;
import static org.junit.jupiter.api.Assertions.*;

final class FluidKindTest {
    @Test void onlyFiveOfTheSixGasesTravelUpward() {
        var gases = new HashSet<FluidKind>();
        var rising = new HashSet<FluidKind>();
        for (var kind : values()) {
            if (kind.gas) gases.add(kind);
            if (kind.rises()) rising.add(kind);
            assertEquals(kind == AIR || kind == BIOGAS, kind.dispersesOnBlockPlacement());
        }
        assertEquals(Set.of(AIR, OXYGEN, HYDROGEN, STEAM, SUPERHEATED_STEAM, BIOGAS), gases);
        assertEquals(Set.of(AIR, OXYGEN, HYDROGEN, STEAM, SUPERHEATED_STEAM), rising);
    }

    @Test void viscosityUsesIntegerTickIntervals() {
        assertEquals(0, SUPERHEATED_STEAM.tickDelay());
        assertEquals(1, STEAM.tickDelay());
        assertEquals(2, AIR.tickDelay());
        assertEquals(5, DISTILLED_WATER.tickDelay());
        assertEquals(15, COOLANT.tickDelay());
        assertEquals(250, CONSTRUCTION_FOAM.tickDelay());
        assertEquals(1250, PAHOEHOE_LAVA.tickDelay());
    }

    @Test void onlyPahoehoeHardensAtOneQuarterOfItsTemperature() {
        assertTrue(PAHOEHOE_LAVA.hardensAgainst(300));
        assertFalse(PAHOEHOE_LAVA.hardensAgainst(301));
        assertFalse(PAHOEHOE_LAVA.hardensAgainst(HOT_WATER.temperature));
        assertFalse(HOT_COOLANT.hardensAgainst(300));
        for (var kind : values()) assertEquals(kind == PAHOEHOE_LAVA ? 10 : 0, kind.light);
    }

    @Test void immersionUsesAbsoluteDensityAndClampsLava() {
        assertEquals(0f, AIR.fogDensity());
        assertEquals(0.08f, STEAM.fogDensity());
        assertEquals(0.3f, SUPERHEATED_STEAM.fogDensity());
        assertEquals(2f, PAHOEHOE_LAVA.fogDensity());
    }

    @Test void allSourcesHaveBothContainerSizesAndPreserveVanillaMilk() {
        assertEquals(18, values().length);
        assertEquals("ic2:cf_cell", CONSTRUCTION_FOAM.cell());
        assertEquals("minecraft:milk_bucket", MILK.bucket());
        assertFalse(FluidContainers.CELLS.containsKey("ic2:milk_bucket"));
        for (var kind : values()) {
            assertEquals(kind.id(), FluidContainers.CELLS.get(kind.cell()));
            assertEquals(kind.id(), FluidContainers.CELLS.get(kind.bucket()));
            assertEquals(kind.cell(), FluidContainers.fill("ic2:fluid_cell", kind.id()));
            assertEquals(kind.bucket(), FluidContainers.fill("minecraft:bucket", kind.id()));
        }
    }

    @EnabledIfEnvironmentVariable(named = "IC2_ORIGINAL_JAR", matches = ".+")
    @Test void everySourceHasAWorldSpriteAnIconAndBucketModels() throws IOException {
        var sprites = new HashSet<String>();
        for (var kind : values()) {
            assertNotNull(resource("blockstates/" + kind.path + ".json"));
            assertNotNull(resource("items/" + kind.path + ".json"));
            if (kind != MILK) {
                assertNotNull(resource("items/" + kind.path + "_bucket.json"));
                assertNotNull(resource("models/item/fluid/" + kind.path + "_bucket.json"));
            }
            sprites.add(kind.texture(false));
            sprites.add(kind.texture(true));
        }
        assertEquals(28, sprites.size());
        for (var sprite : sprites) {
            String path = "textures/" + sprite + ".png";
            var texture = ImageIO.read(resource(path));
            assertEquals(0, texture.getHeight() % texture.getWidth(), sprite);
            assertNotNull(resource(path + ".mcmeta"), sprite);
        }
    }

    private static java.net.URL resource(String name) {
        return FluidKindTest.class.getResource("/assets/ic2/" + name);
    }
}
