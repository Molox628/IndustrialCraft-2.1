package ic2test.cells;

import dev.architectury.event.events.common.CommandRegistrationEvent;
import ic2.port.logic.Recipes;
import java.util.List;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;

final class RecipePolicyProbe {
    private static RecipeManager last;

    private static RecipeManager circuitManager;
    static void register() {
        for (boolean strict : List.of(true,false))
            CommandRegistrationEvent.EVENT.register((dispatcher, build, selection) -> dispatcher.register(
                Commands.literal("ic2_test_circuits_"+strict).executes(context -> {
                    var source=context.getSource();
                    try {
                        var manager=source.getServer().getRecipeManager();
                        if (manager==circuitManager) return 0;
                        verifyCircuits(source.getLevel(),manager,strict);
                        circuitManager=manager;
                        source.sendSuccess(() -> Component.literal("IC2_CIRCUITS_PASS"),false);
                        return 1;
                    } catch (RuntimeException | AssertionError e) {
                        e.printStackTrace();
                        source.sendFailure(Component.literal("IC2_CIRCUITS_FAIL "+e));
                        return 0;
                    }
                })));
        CommandRegistrationEvent.EVENT.register((dispatcher, build, selection) -> dispatcher.register(
                Commands.literal("ic2_test_recipe_settings").executes(context -> {
                    var source=context.getSource();
                    try {
                        var manager=source.getServer().getRecipeManager();
                        if (manager==last) return 0;
                        verify(source.getLevel(),manager);
                        last=manager;
                        source.sendSuccess(() -> Component.literal("IC2_RECIPE_POLICY_PASS"),false);
                        return 1;
                    } catch (RuntimeException | AssertionError e) {
                        e.printStackTrace();
                        source.sendFailure(Component.literal("IC2_RECIPE_POLICY_FAIL "+e));
                        return 0;
                    }
                })));
    }

    static ItemStack stack(String name) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.parse(name)).orElseThrow().getDefaultInstance();
    }

    static void checkGrid(ServerLevel world, RecipeManager recipes, boolean permitted, String target, ItemStack... in) {
        var grid=CraftingInput.of(3,in.length/3,List.of(in));
        var match=recipes.getRecipeFor(RecipeType.CRAFTING,grid,world);
        if (match.isPresent()!=permitted || match.isPresent() &&
                !match.get().value().assemble(grid).is(stack(target).getItem()))
            throw new AssertionError("Circuit grid "+target+" expected "+permitted+" actual "+match);
    }

    static void verifyCircuits(ServerLevel world,RecipeManager recipes,boolean strict) {
        var keys=java.util.Set.of("nuke","progression/small_iron_dust_hidden","progression/small_iron_dust_hidden_reverse",
                "vanilla_bucket","vanilla_glowstone_dust","vanilla_gunpowder","vanilla_piston",
                "vanilla_rail","vanilla_torch","progression/industrial_diamond_exchange","vanilla_sticky_piston");
        for (String path:keys) {
            var key=ResourceKey.create(Registries.RECIPE,Identifier.parse("ic2:"+path));
            byKey(recipes,"ic2:"+path,!strict || !path.equals("vanilla_bucket"));
            recipes.listDisplaysForRecipe(key,display->{ throw new AssertionError("Revealed secret "+path); });
            if (recipes.getLearnableRecipes().stream().anyMatch(entry -> entry.id().equals(key)))
                throw new AssertionError("Learnable secret "+path);
        }
        var publicRecipes=new java.util.ArrayList<>();
        recipes.listDisplaysForRecipe(ResourceKey.create(Registries.RECIPE,Identifier.parse("ic2:generator")),publicRecipes::add);
        if (publicRecipes.isEmpty()) throw new AssertionError("Missing visible generator recipe");
        var tin=stack("ic2:tin_ingot");
        checkGrid(world,recipes,!strict,"minecraft:bucket",tin,ItemStack.EMPTY,tin,ItemStack.EMPTY,tin,ItemStack.EMPTY);
        var redstone=new ItemStack(Items.REDSTONE);
        var lapis=stack("ic2:lapis_dust");
        var spareBasic=new ItemStack(Items.PAPER);
        var spareAdvanced=new ItemStack(Items.FEATHER);
        var basic=stack("ic2:circuit");
        var advanced=stack("ic2:advanced_circuit");
        if (!spareBasic.is(net.minecraft.tags.TagKey.create(Registries.ITEM,Identifier.parse("c:circuits/basic"))) ||
            !spareAdvanced.is(net.minecraft.tags.TagKey.create(Registries.ITEM,Identifier.parse("c:circuits/advanced"))))
            throw new AssertionError("Missing third party circuits");
        for (var circuit : List.of(basic,spareBasic,spareAdvanced))
            checkGrid(world,recipes,circuit==basic || (!strict && circuit==spareBasic),"ic2:electric_furnace",
                    ItemStack.EMPTY,circuit,ItemStack.EMPTY,redstone,stack("ic2:iron_furnace"),redstone);
        for (var circuit : List.of(advanced,spareAdvanced,spareBasic))
            checkGrid(world,recipes,circuit==advanced || (!strict && circuit==spareAdvanced),"ic2:lapotron_crystal",
                    lapis,circuit,lapis,lapis,stack("ic2:energy_crystal"),lapis,lapis,circuit,lapis);
    }

    static void byKey(RecipeManager recipes,String id,boolean enabled) {
        var key=ResourceKey.create(Registries.RECIPE,Identifier.parse(id));
        if (recipes.byKey(key).isPresent()!=enabled) throw new AssertionError("lookup "+id+" expected "+enabled);
        long count=recipes.getRecipes().stream().filter(r->r.id().equals(key)).count();
        if (!enabled && recipes.getLearnableRecipes().stream().anyMatch(r -> r.id().equals(key)))
            throw new AssertionError("Hidden recipe remains learnable "+id);
        if (count!=(enabled?1:0)) throw new AssertionError("book entry "+id+" x"+count);
    }

    static void verify(ServerLevel world,RecipeManager recipes) {
        var uu = new ic2.port.logic.UuIndex();
        uu.resolve();
        for (var id: List.of("ic2:coin","ic2:slag","ic2:generator","ic2:macerator","minecraft:ender_chest"))
            if (Double.isFinite(uu.get(id))) throw new AssertionError("priced "+id+" "+uu.get(id));
        java.util.Map.of("minecraft:bucket",4330835.025, "minecraft:iron_ingot",74.63641798863821,
                "minecraft:tnt",603597.1111111111, "minecraft:stone",15.0, "minecraft:diamond",2879.305260533533)
                .forEach((id,price) -> {
                    if (!(Math.abs(uu.get(id)-price)<1e-7)) throw new AssertionError("UU "+id+" "+uu.get(id));
                });
        for (var id: List.of("minecraft:tnt","minecraft:ender_chest","ic2:macerator","ic2:vanilla_bucket"))
            byKey(recipes,id,false);
        for (var id: List.of("minecraft:bucket","ic2:generator","ic2:vanilla_iron_ingot_2"))
            byKey(recipes,id,true);
        for (var id : List.of("ic2:tin_ingot","minecraft:iron_ingot")) {
            var metal=BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).orElseThrow().getDefaultInstance();
            var o=ItemStack.EMPTY;
            var grid=CraftingInput.of(3,2,List.of(metal,o,metal,o,metal,o));
            var recipe=recipes.getRecipeFor(RecipeType.CRAFTING,grid,world);
            if (id.equals("ic2:tin_ingot") ? recipe.isPresent() :
                    !recipe.orElseThrow().value().assemble(grid).is(Items.BUCKET))
                throw new AssertionError("Bucket grid "+id);
        }
        if (recipes.getRecipeFor(RecipeType.SMELTING,new SingleRecipeInput(new ItemStack(Items.RAW_IRON)),
                world).isEmpty()) throw new AssertionError("purge must preserve smelting");
        if (Recipes.find("metal_former",2,"ic2:iron_casing")!=null ||
                Recipes.find("metal_former",2,"ic2:copper_plate")==null ||
                Recipes.find("blast_furnace",0,"minecraft:iron_ingot")!=null ||
                Recipes.all().stream().anyMatch(recipe->recipe.outputs().stream()
                        .anyMatch(o->o.id().equals("ic2:coin") || o.id().equals("ic2:slag"))))
            throw new AssertionError("Machine registry and lookup disagree");
    }
}
