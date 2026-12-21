package ic2.port.transport;

import java.util.List;
import org.junit.jupiter.api.Test;
import static ic2.port.transport.UpgradeRules.*;
import static ic2.port.transport.UpgradeRules.Operator.*;
import static org.junit.jupiter.api.Assertions.*;

class UpgradeRulesTest {
    @Test void selectionToggleAndPerAdjacentInventoryRate() {
        for (int side = 1; side <= 6; side++) {
            assertEquals(side, toggleFace(0, side));
            assertEquals(0, toggleFace(side, side));
        }
        assertThrows(IllegalArgumentException.class, () -> toggleFace(2, 7));
        assertEquals(0, perNeighbor(0));
        assertEquals(1, perNeighbor(1));
        assertEquals(4, perNeighbor(2));
        assertEquals(16, perNeighbor(3));
        assertEquals(64, perNeighbor(4));
        assertEquals(256, perNeighbor(5));
        assertEquals(256, perNeighbor(64));
    }

    @Test void originalFamilyIdsAndDynamicMetadata() {
        var tin = LegacyVariant.of("ic2:tin_plate", 0);
        var copper = LegacyVariant.of("ic2:copper_plate", 0);
        assertEquals("ic2:plate", tin.family());
        assertEquals(copper.family(), tin.family());
        assertEquals(8, tin.meta());
        assertEquals(1, copper.meta());
        assertEquals(26, LegacyVariant.electricMetadata(0, 10000));
        assertEquals(13, LegacyVariant.electricMetadata(5000, 10000));
        assertEquals(0, LegacyVariant.electricMetadata(10000, 10000));
        var cable = LegacyVariant.of("ic2:copper_cable", 0);
        var coated = LegacyVariant.of("ic2:insulated_copper_cable", 0);
        assertEquals(cable.meta(), coated.meta());
        assertNotEquals(cable.tag(), coated.tag());
        assertEquals("minecraft:wool", LegacyVariant.of("minecraft:red_wool", 0).family());
        assertEquals(14, LegacyVariant.of("minecraft:red_wool", 0).meta());
        assertEquals(57, LegacyVariant.of("minecraft:iron_pickaxe", 57).meta());
    }

    @Test void plainTerracottaIsSeparateEvenWithoutMetadataMatching() {
        var plain = LegacyVariant.of("minecraft:terracotta", 0);
        var white = LegacyVariant.of("minecraft:white_terracotta", 0);
        var red = LegacyVariant.of("minecraft:red_terracotta", 0);
        assertEquals(plain.meta(), white.meta());
        assertNotEquals(plain.family(), white.family());
        assertEquals(white.family(), red.family());
        assertNotEquals(white.meta(), red.meta());
    }

    @Test void flattenedVanillaItemsRetainTheirPreFlatteningFamilies() {
        for (var tuple : List.of("enchanted_golden_apple golden_apple 1", "chipped_anvil anvil 1",
                "chiseled_stone_bricks stonebrick 3", "dark_prismarine prismarine 2",
                "pink_tulip red_flower 7", "fern tallgrass 2", "mossy_cobblestone_wall cobblestone_wall 1",
                "chiseled_quartz_block quartz_block 1", "white_banner banner 15", "black_banner banner 0",
                "cut_red_sandstone red_sandstone 2", "dragon_head skull 5", "quartz_slab stone_slab 7")) {
            var parts = tuple.split(" ");
            var actual = LegacyVariant.of("minecraft:" + parts[0], 99);
            assertEquals("minecraft:" + parts[1], actual.family(), tuple);
            assertEquals(Integer.parseInt(parts[2]), actual.meta(), tuple);
        }
        assertEquals(7, LegacyVariant.of("other:chipped_anvil", 7).meta());
    }

    @Test void directAndIgnoredControlsAndNoSampleRule() {
        var meta = Rule.OFF.withMode(Mode.DIRECT);
        var energy = Rule.OFF.withMode(Mode.DIRECT);
        assertTrue(EMPTY.matches(1, -1, 8, -1));
        assertFalse(EMPTY.withoutSamples());
        var direct = new UpgradeRules(meta, energy, Nbt.IGNORED);
        assertTrue(direct.matches(1, 1000, 1, 1000));
        assertFalse(direct.matches(1, 999, 1, 1000));
        assertFalse(direct.matches(1, 1000, 8, 1000));
        assertFalse(direct.matches(1, -1, 1, -1));
        var threshold = new Rule(Mode.COMPARISON, 2, LESS, -1, LESS);
        assertFalse(new UpgradeRules(meta, threshold, Nbt.EXACT).withoutSamples());
        var noSamples = new UpgradeRules(threshold, threshold, Nbt.IGNORED);
        assertTrue(noSamples.withoutSamples());
        assertTrue(noSamples.permits(3, 3));
        assertFalse(noSamples.permits(2, 3));
    }

    @Test void inequalitiesHaveTheSameHandednessAsTheEditor() {
        var ascending = new Rule(Mode.RANGE, 2000, LESS_OR_EQUAL, 3000, LESS);
        assertFalse(ascending.permits(1999));
        assertTrue(ascending.permits(2000));
        assertTrue(ascending.permits(2999));
        assertFalse(ascending.permits(3000));
        assertTrue(ascending.flipExtra().permits(3000));
        var descending = new Rule(Mode.RANGE, 30, GREATER, 20, GREATER_OR_EQUAL);
        assertFalse(descending.permits(19));
        assertTrue(descending.permits(20));
        assertTrue(descending.permits(29));
        assertFalse(descending.permits(30));
        assertEquals(LESS, descending.withOperator(LESS_OR_EQUAL).extraComp());
    }

    @Test void editorRejectsMalformedValuesAndSavesIncompleteRangesSafely() {
        assertEquals(-1, parseNumber(""));
        assertEquals(Integer.MAX_VALUE, parseNumber("2147483647"));
        for (var input : List.of("1e2", "-1", "+1", " 2 ", "2147483648", "00000000000"))
            assertThrows(NumberFormatException.class, () -> parseNumber(input));
        var rule = Rule.OFF.withMode(Mode.RANGE);
        assertEquals(Mode.DIRECT, rule.saved().mode());
        assertEquals(Mode.COMPARISON, rule.withNumber(false, 1).saved().mode());
        assertEquals(Mode.COMPARISON, rule.withNumber(true, 2).saved().mode());
        assertEquals(Mode.RANGE, rule.withNumber(false, 1).withNumber(true, 2).saved().mode());
    }
}
