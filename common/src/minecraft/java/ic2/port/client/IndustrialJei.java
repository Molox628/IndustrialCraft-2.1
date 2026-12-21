package ic2.port.client;

import ic2.port.logic.Recipes;
import ic2.port.logic.MachineProcessor;
import ic2.port.devices.WorkbenchMenu;
import mezz.jei.api.constants.RecipeTypes;
import ic2.port.logic.Recipes.Recipe;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;

@JeiPlugin
public final class IndustrialJei implements IModPlugin {
    private final List<Category> categories = new ArrayList<>();
    private final List<DeviceJei> deviceRecipes = new ArrayList<>();
    private final List<MachineCannerJei> fluidRecipes = new ArrayList<>();
    @Override public Identifier getPluginUid() { return Identifier.fromNamespaceAndPath("ic2","experimental"); }
    @Override public void onRuntimeAvailable(mezz.jei.api.runtime.IJeiRuntime runtime) {
        if (!ic2.port.config.ExperimentalConfig.flag("misc/hideSecretRecipes",true)) return;
        var manager=runtime.getRecipeManager();
        var hidden=manager.createRecipeLookup(RecipeTypes.CRAFTING).get()
                .filter(ic2.port.config.RecipeSettings::secret).toList();
        if (!hidden.isEmpty()) manager.hideRecipes(RecipeTypes.CRAFTING,hidden);
    }

    @Override public void registerGuiHandlers(mezz.jei.api.registration.IGuiHandlerRegistration registration) {
        registration.addGuiContainerHandler(MachineScreen.class, new MachineRecipeLinks());
        registration.addGuiContainerHandler(DeviceScreen.class, new DeviceJei.Links());
        registration.addRecipeClickArea(WorkbenchScreen.class,90,61,22,15,RecipeTypes.CRAFTING);
    }
    @Override public void registerRecipeTransferHandlers(IRecipeTransferRegistration registration) {
        // Vanilla-compatible 3x3 matrix, distinct from the two 2x1 tool recipes and local buffer.
        registration.addRecipeTransferHandler(WorkbenchMenu.class,WorkbenchMenu.type.get(),RecipeTypes.CRAFTING,
                37,9,0,36);
    }
    @Override public void registerCategories(IRecipeCategoryRegistration registration) {
        categories.clear();
        fluidRecipes.clear();
        var machines = new ArrayList<>(Recipes.all().stream().map(Recipe::machine).distinct().toList());
        machines.add(MachineProcessor.SOLID);
        for (String machine : machines) {
            ItemStack catalyst = stacks(new Recipes.Stack("ic2:"+machine,1)).getFirst();
            Category category = new Category(machine,IRecipeType.create("ic2",machine,Recipe.class),catalyst,
                    registration.getJeiHelpers().getGuiHelper().createDrawableItemStack(catalyst));
            categories.add(category);
            registration.addRecipeCategories(category);
        }
        long bucket = registration.getJeiHelpers().getPlatformFluidHelper().bucketVolume();
        deviceRecipes.clear();
        for (String machine : List.of("coke_kiln","electrolyzer","liquid_heat_exchanger")) {
            ItemStack catalyst = stacks(new Recipes.Stack("ic2:"+machine,1)).getFirst();
            var icon = registration.getJeiHelpers().getGuiHelper().createDrawableItemStack(catalyst);
            var category = new DeviceJei(machine,catalyst,icon,bucket);
            deviceRecipes.add(category);
            registration.addRecipeCategories(category);
        }
        for (boolean bottler : new boolean[]{false,true}) {
            String machine = bottler ? MachineProcessor.BOTTLER : "canner";
            ItemStack catalyst = stacks(new Recipes.Stack("ic2:"+machine,1)).getFirst();
            var icon = registration.getJeiHelpers().getGuiHelper().createDrawableItemStack(catalyst);
            for (int mode=1; mode <= (bottler ? 2 : 3); mode++) {
                var fluid = new MachineCannerJei(mode,bottler,catalyst,icon,bucket);
                fluidRecipes.add(fluid);
                registration.addRecipeCategories(fluid);
            }
        }
    }
    @Override public void registerRecipes(IRecipeRegistration registration) {
        var recipes = Recipes.all();
        for (var c : deviceRecipes) registration.addRecipes(c.getRecipeType(),c.displays());
        for (var c : fluidRecipes) registration.addRecipes(c.getRecipeType(),c.displays());
        for (var c : categories) registration.addRecipes(c.type(),recipes.stream()
                .filter(r -> c.machine().equals(MachineProcessor.SOLID) ? MachineProcessor.solid(r)
                        : r.machine().equals(c.machine()))
                .filter(r -> !stacks(r.input()).isEmpty())
                .filter(r -> r.secondary()==null || !stacks(r.secondary()).isEmpty())
                .filter(r -> r.outputs().stream().noneMatch(s -> stacks(s).isEmpty())).toList());
    }
    @Override public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        for (var c : deviceRecipes) registration.addCraftingStation(c.getRecipeType(),c.catalyst());
        for (var c : fluidRecipes) registration.addCraftingStation(c.getRecipeType(),c.catalyst());
        for (var c : categories) {
            registration.addCraftingStation(c.type(),c.catalyst());
            if (c.machine().equals("electric_furnace"))
                registration.addCraftingStation(c.type(),stacks(new Recipes.Stack("ic2:iron_furnace",1)).getFirst(),
                        stacks(new Recipes.Stack("ic2:induction_furnace",1)).getFirst());
        }
    }
    private static List<ItemStack> stacks(Recipes.Stack stack) {
        var registry = BuiltInRegistries.ITEM;
        if (stack.id().equals("ic2:silver_ore"))
            return registry.get(TagKey.create(Registries.ITEM,Identifier.parse("c:ores/silver"))).stream()
                    .flatMap(tag -> tag.stream()).map(holder -> new ItemStack(holder.value(),stack.count())).toList();
        return registry.getOptional(Identifier.parse(stack.id())).stream()
                .map(item -> new ItemStack(item,stack.count())).toList();
    }
    private record Category(String machine, IRecipeType<Recipe> type, ItemStack catalyst,
                            IDrawable icon) implements IRecipeCategory<Recipe> {
        @Override public IRecipeType<Recipe> getRecipeType() { return type; }
        @Override public Component getTitle() { return catalyst.getHoverName(); }
        @Override public IDrawable getIcon() { return icon; }
        @Override public int getWidth() { return 148; }
        @Override public int getHeight() { return 44; }
        @Override public void setRecipe(IRecipeLayoutBuilder builder,Recipe r,IFocusGroup focuses) {
            builder.addInputSlot(5,5).setStandardSlotBackground().addItemStacks(stacks(r.input()));
            if (r.secondary()!=null) builder.addInputSlot(25,5).setStandardSlotBackground().addItemStacks(stacks(r.secondary()));
            int x=78;
            for (var out:r.outputs()) {
                builder.addOutputSlot(x,5).setStandardSlotBackground().addItemStacks(stacks(out));
                x+=22;
            }
        }
        @Override public void draw(Recipe r,IRecipeSlotsView view,GuiGraphicsExtractor g,double mouseX,double mouseY) {
            var font=Minecraft.getInstance().font;
            g.text(font,"→",51,9,0xff404040,false);
            var detail = switch (machine) {
                case "metal_former" -> Component.translatable("gui.ic2.metal_former."+r.mode());
                case "canner" -> Component.translatable("gui.ic2.canner.mode.0");
                case "solid_canner" -> Component.literal("400 EU");
                case "ore_washing_plant" -> Component.literal(r.requirement()+" mB H₂O");
                case "blast_furnace" -> Component.literal(r.requirement()+" mB/t").append(" ").append(Component.translatable("item.ic2.air_cell"));
                case "centrifuge" -> Component.literal(r.requirement()+" HU");
                case "block_cutter" -> Component.literal("≥ "+r.requirement());
                default -> Component.empty();
            };
            g.text(font,detail,4,30,0xff404040,false);
        }
    }
}
