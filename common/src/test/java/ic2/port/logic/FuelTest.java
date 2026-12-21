package ic2.port.logic;

import ic2.port.catalog.CreativeCatalog;
import ic2.port.config.ExperimentalConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import static org.junit.jupiter.api.Assertions.*;

final class FuelTest {
    private static final List<String> VANILLA = List.of("coal","coal_block","stick","blaze_rod","oak_sapling",
            "oak_log","oak_planks","oak_slab","wooden_pickaxe","sugar_cane","cactus","lava_bucket","redstone",
            "oak_boat","bowl","ladder","bow","white_wool","oak_pressure_plate","chest","bookshelf","white_carpet",
            "oak_trapdoor","oak_door","oak_sign","oak_fence","oak_fence_gate","white_banner","fishing_rod","oak_button");

    static Stream<Arguments> legacy() throws Exception {
        Path probe = Path.of("tools/legacy/crafting-fuels.tsv");
        if (!Files.exists(probe)) probe = Path.of("..").resolve(probe);
        List<String> lines=Files.readAllLines(probe);
        assertEquals(41,lines.size());
        return lines.stream().skip(1).map(row -> {
            String[] fields = row.split("\t",-1);
            int index=Integer.parseInt(fields[0]);
            String item=index < 628 ? CreativeCatalog.STACKS.get(index).id() : "minecraft:"+VANILLA.get(index-628);
            return Arguments.of(item, Integer.parseInt(fields[2]), Integer.parseInt(fields[3]));
        });
    }

    @ParameterizedTest(name="{0} generator fuel {1}, iron furnace {2}")
    @MethodSource("legacy")
    void ratesFromRealItemInfo(String item,int normal,int furnace) {
        assertEquals(normal,Machine.fuelTime(item));
        assertEquals(furnace,Machine.fuelTime(item,true));
        assertEquals(normal>0,new Machine("generator").accepts(0,item));
        assertEquals(furnace>0,new Machine("iron_furnace").accepts(2,item));
    }

    @Test void burningScrapHonorsTheServerSetting(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("IC2.ini");
        Files.writeString(file,"[misc]\nallowBurningScrap = false\n");
        try {
            ExperimentalConfig.load(directory);
            assertEquals(0,Machine.fuelTime("ic2:scrap",true));
            assertEquals(0,Machine.fuelTime("ic2:scrap_box"));
            assertEquals(3200,Machine.fuelTime("ic2:coke"));
        } finally {
            Files.delete(file);
            ExperimentalConfig.load(directory);
        }
    }

    @Test void namesOutsideTheFuelFamiliesAreRejected() {
        for(String id : List.of("minecraft:stone_slab","minecraft:iron_door","minecraft:crimson_planks",
                "minecraft:iron_trapdoor","ic2:iron_scaffold","example:oak_log","minecraft:lightning_rod"))
            assertEquals(0,Machine.fuelTime(id,true),id);
        assertEquals(300,Machine.fuelTime("minecraft:stripped_dark_oak_log"));
        assertEquals(67,Machine.fuelTime("minecraft:light_gray_carpet"));
    }
}
