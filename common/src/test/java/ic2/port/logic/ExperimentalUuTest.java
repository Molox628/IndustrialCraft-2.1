package ic2.port.logic;

import ic2.port.PrivateReference;
import ic2.port.catalog.CreativeCatalog;
import ic2.port.config.ExperimentalConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

@ic2.port.assets.RequiresImport
class ExperimentalUuTest {
    private static Path reference(String name) {
        Path file=Path.of("tools/legacy/"+name+".tsv");
        return Files.isRegularFile(file) ? file : Path.of("..").resolve(file);
    }

    @Test void replayAllForgeGraphNodesIncludingUnreachableItems() throws Exception {
        var result=new ExperimentalUu();
        var rows=Files.readAllLines(reference("crafting-prices"));
        assertEquals(984,result.size());
        assertEquals(rows.size()-1,result.size());
        int finite=0;
        for (int node=0; node<result.size(); node++) {
            String[] expected=rows.get(node+1).split("\t");
            double value=Double.parseDouble(expected[1]);
            if (Double.isFinite(value)) {
                assertEquals(value,result.value(node),Math.max(1e-8,Math.abs(value)*1e-10),expected[0]);
                finite++;
            } else assertEquals(Double.POSITIVE_INFINITY,result.value(node),expected[0]);
        }
        assertEquals(559,finite);
    }

    @Test void disablingRecipesChangesOnlyTheExpectedPatterns() throws Exception {
        var settings = new RecipePolicy("minecraft:bucket, ic2:te@47, ic2:misc_resource#slag, minecraft:stone",
                "minecraft:tnt, minecraft:iron_ingot, ic2:te@3",false,true,(i,t) -> false);
        var result = new ExperimentalUu((i,t) -> false,settings);
        var original = Files.readAllLines(reference("crafting-prices"));
        var changes = Files.readAllLines(reference("recipe-changes")).stream().skip(1)
                .map(row -> row.split("\t")).collect(Collectors.toMap(a -> a[0], a -> a[1]));
        assertEquals(32,changes.size());
        for (int n=0;n<result.size();n++) {
            var baseline=original.get(n+1).split("\t");
            var key=baseline[0];
            double value=Double.parseDouble(changes.getOrDefault(key,baseline[1]));
            changes.remove(key);
            if (Double.isFinite(value)) assertEquals(value,result.value(n),Math.max(1e-8,value*1e-10),key);
            else assertEquals(value,result.value(n),key);
        }
        assertTrue(changes.isEmpty());
    }

    @Test void integratedScannerUsesTheReferenceSlotAndOnlyRecordsAPricedPattern() throws Exception {
        var slots = PrivateReference.legacy("slot-rules.tsv");
        var result=new UuIndex(true);
        result.resolve();
        String column=Files.readAllLines(slots).stream()
                .filter(r -> r.startsWith("scanner\t37\t55\t35\t")).findFirst().orElseThrow().split("\t")[8];
        Set<Integer> accepted=Arrays.stream(column.split(",")).map(Integer::parseInt).collect(Collectors.toSet());
        assertEquals(197,accepted.size());
        var samples=CreativeCatalog.STACKS;
        for (int i=0;i<samples.size();i++) {
            String id=samples.get(i).id();
            String target=result.find(id);
            assertEquals(accepted.contains(i),!target.isEmpty(),i+" "+id+" -> "+target);
            if (!target.isEmpty()) {
                assertTrue(result.get(target)>0 && Double.isFinite(result.get(target)),id);
                assertEquals(target,result.find(target),id);
            }
        }
        assertEquals("minecraft:copper_ore",result.find("ic2:basalt"));
        assertEquals("ic2:iron_scaffold",result.find("ic2:reinforced_wood_scaffold"));
        assertEquals("",result.find("ic2:frequency_transmitter"));
        assertEquals("",result.find("ic2:nuke"));
        assertEquals("ic2:energy_crystal",result.find("ic2:energy_crystal"));
        assertEquals(101.10262572949734,result.milliBuckets("ic2:energy_crystal"),1e-9);
    }

    @Test void serverUsesTheForgePriceInsteadOfAFlattenedRecipeShortcut() {
        var index=new UuIndex();
        index.resolve();
        assertEquals(70956.08824729972,index.get("ic2:frequency_transmitter"),1e-8);
        assertEquals(2410.159310182532,index.get("minecraft:diamond"),1e-8);
        assertEquals(0.01,index.milliBuckets("minecraft:cobblestone"));
        assertTrue(index.hasLegacyEntry("ic2:generator"));
        assertFalse(index.hasLegacyEntry("other_mod:generator"));
        assertEquals(Double.POSITIVE_INFINITY,index.get("ic2:generator"));
    }

    @Test void alteredInitialPricePropagatesThroughTheGraph(@TempDir Path dir) throws Exception {
        Path ini=dir.resolve("IC2.ini");
        Files.writeString(ini,"[balance / uu-values / predefined]\nIC2:misc_resource#iridium_shard=7\n");
        try {
            ExperimentalConfig.load(dir);
            var index=new UuIndex();
            index.resolve();
            assertEquals(7,index.get("ic2:iridium_shard"));
            assertTrue(index.get("ic2:iridium_ore")<12000);
        } finally {
            Files.deleteIfExists(ini);
            ExperimentalConfig.load(dir);
        }
    }
}
