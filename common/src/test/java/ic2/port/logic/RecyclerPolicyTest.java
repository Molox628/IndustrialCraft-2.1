package ic2.port.logic;

import ic2.port.config.ExperimentalConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class RecyclerPolicyTest {
    @Test void defaultsUseMetadataZero() {
        var list=new RecyclerPolicy();
        for (String id : new String[]{"minecraft:glass_pane","minecraft:stick","minecraft:snowball",
                "minecraft:snow","minecraft:snow_block","ic2:wood_scaffold"})
            assertFalse(list.eligible(id, (i,t) -> false),id);
        assertTrue(list.eligible("ic2:iron_scaffold",(i,t) -> false));
        assertTrue(list.eligible("ic2:reinforced_wood_scaffold",(i,t) -> false));
    }

    @Test void namedVariantsAndWildcardsSurviveFlattening() {
        var list=new RecyclerPolicy("IC2:resource#tin_ore,IC2:scaffold@*,minecraft:stone@5,minecraft:oak_planks","");
        for (String id : new String[]{"ic2:tin_ore","ic2:iron_scaffold","ic2:reinforced_iron_scaffold",
                "minecraft:andesite","minecraft:oak_planks"})
            assertFalse(list.eligible(id,(i,t) -> false),id);
        assertTrue(list.eligible("ic2:lead_ore",(i,t) -> false));
        assertTrue(list.eligible("minecraft:stone",(i,t) -> false));
        assertTrue(list.eligible("minecraft:spruce_planks",(i,t) -> false));
    }

    @Test void tagsAndWhitelistReplaceTheBlacklist() {
        var list=new RecyclerPolicy("minecraft:stick","minecraft:stick,OreDict:ingotTin,#c:ores/gold");
        assertTrue(list.eligible("minecraft:stick",(i,t) -> false));
        assertTrue(list.eligible("example:tin",(i,t) -> t.equals("c:ingots/tin")));
        assertTrue(list.eligible("example:rubble",(i,t) -> t.equals("c:ores/gold")));
        assertFalse(list.eligible("minecraft:diamond",(i,t) -> false));
    }

    @ic2.port.assets.RequiresImport
    @Test void uuRebuildUsesExactlyTheSameTagLookup(@TempDir Path temp) throws Exception {
        Path config=temp.resolve("IC2.ini");
        try {
            Files.writeString(config,"[balance]\nrecyclerWhitelist = OreDict:gemDiamond\n");
            ExperimentalConfig.load(temp);
            var graph=new UuIndex(false,(item,tag) -> item.equals("minecraft:diamond") && tag.equals("c:gems/diamond"));
            assertEquals(11.77 + 8 * graph.get("minecraft:diamond"),graph.get("ic2:scrap"),1e-7);
            assertEquals(Double.POSITIVE_INFINITY,new UuIndex().get("ic2:scrap"));
        } finally {
            Files.deleteIfExists(config);
            ExperimentalConfig.load(temp);
        }
    }
}
