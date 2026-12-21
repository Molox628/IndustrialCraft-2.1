package ic2.port.logic;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;

final class RecipePolicyTest {
    private static RecipePolicy rules(String industrial,String foreign,boolean coins,boolean chest) {
        return new RecipePolicy(industrial,foreign,coins,chest,
                (id,tag) -> id.equals("ic2:tin_ingot") && tag.equals("c:ingots/tin"));
    }

    @ParameterizedTest
    @CsvSource({
            "ic2:crafting@38,ic2:coin,ic2:circuit",
            "IC2:te@47,ic2:macerator,ic2:generator",
            "ic2:te@*,ic2:generator,ic2:tin_plate",
            "ic2:te@32767,ic2:batbox,ic2:coin",
            "ic2:crafting#coin,ic2:coin,ic2:circuit",
            "ic2:plate#tin,ic2:tin_plate,ic2:dense_tin_plate",
            "ic2:dust#tin,ic2:tin_dust,ic2:tin_ingot",
            "ic2:tin_ingot,ic2:tin_ingot,ic2:tin_dust",
            "OreDict:ingotTin,ic2:tin_ingot,ic2:tin_dust",
            "'#c:ingots/tin',ic2:tin_ingot,ic2:tin_dust",
            "minecraft:bucket, minecraft:bucket, minecraft:water_bucket"
    })
    void checksRecipeNamespaceIndependentlyOfTheOutput(String spec,String blocked,String kept) {
        var policy=rules(" , "+spec+" , ",kept,true,false);
        assertTrue(policy.configured());
        assertFalse(policy.industrial(blocked));
        assertTrue(policy.industrial(kept));
        assertFalse(policy.crafting("ic2",blocked));
        assertTrue(policy.crafting("minecraft",blocked));
        assertFalse(policy.crafting("other",kept));
        assertTrue(policy.crafting("ic2",kept));
    }

    @ic2.port.assets.RequiresImport
    @Test void builtInCanningBypassesConfigRecipeFiles() {
        assertTrue(rules("ic2:filled_tin_can","",true,false).machine(
                Recipes.find("canner",0,"minecraft:potato","ic2:tin_can")));
    }

    @ic2.port.assets.RequiresImport
    @Test void coinSwitchDoesNotRemoveRecipesUsingCoins() {
        var policy=rules("","",false,false);
        assertFalse(policy.machine(Recipes.find("metal_former",2,"ic2:iron_casing")));
        assertTrue(policy.machine(Recipes.find("metal_former",2,"ic2:tin_plate")));
        assertTrue(policy.crafting("ic2","minecraft:iron_ingot"));
        assertTrue(policy.crafting("other","ic2:coin"));
    }

    @ic2.port.assets.RequiresImport
    @Test void disablingOneSecondaryProductCancelsTheWholeRecipe() {
        var recipe=Recipes.find("blast_furnace",0,"minecraft:iron_ingot");
        for (String id:List.of("ic2:steel_ingot","ic2:slag"))
            assertFalse(rules(id,"",true,false).machine(recipe));
        assertTrue(rules("","ic2:slag",true,false).machine(recipe));
    }

    @Test void enderChestSettingIsExplicitAndIndependentOfPersonalStorage() {
        var defaults=rules("","",true,false);
        assertFalse(defaults.configured());
        assertTrue(defaults.crafting("minecraft","minecraft:ender_chest"));
        var disabled=rules("","",true,true);
        assertFalse(disabled.enderChest());
        assertFalse(disabled.crafting("minecraft","minecraft:ender_chest"));
        assertTrue(disabled.crafting("ic2","ic2:personal_chest"));
    }
}
