package ic2.port.mining;

import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OreSelectionTest {
    @Test void oldResourceVariantsRemainDistinct() {
        var config = OreSelection.parse("ic2:resource#silver_block,ic2:resource@1, ic2:resource@3, ic2:resource#tin_ore");
        assertEquals(Set.of("minecraft:copper_ore", "ic2:tin_ore", "ic2:silver_block"), config.items());
        assertEquals(16, OreSelection.parse("ic2:resource@*").items().size());
        assertEquals(OreSelection.parse("ic2:resource@*"), OreSelection.parse("ic2:resource@32767"));
    }
    @Test void blockMetadataAndWildcardDoNotBroadenUnrecognizedEntries() {
        var config = OreSelection.parse("minecraft:stone@1, minecraft:torch@0, minecraft:log2@*, mod:rock@*,"
                + " ic2:resource@18, ic2:resource@-1, minecraft:stone@bad, mod:mystery@7, ,");
        assertEquals(Set.of("minecraft:granite", "minecraft:torch", "minecraft:acacia_log",
                "minecraft:dark_oak_log", "mod:rock"), config.items());
        assertTrue(OreSelection.parse("").items().isEmpty());
    }
    @Test void forgeClassesMapToCommonTags() {
        var config = OreSelection.parse("OreDict:oreTin, OreDict:blockSteel, OreDict:dustRedstone,"
                + " OreDict:oreGreenSapphire, #example:mine_this, OreDict:logWood, #c:ores/tin");
        assertEquals(Set.of("c:ores/tin", "c:storage_blocks/steel", "c:dusts/redstone",
                "c:ores/green_sapphire", "example:mine_this", "minecraft:logs"), config.tags());
    }
}
