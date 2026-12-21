package ic2.port.client;

import ic2.port.logic.FluidContainers;
import ic2.port.logic.MachineCanner;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import static ic2.port.logic.MachineCanner.*;

/** Fluid recipes use IC2's mB-based ports and the same sprite and tank scales as the machine. */
record MachineCannerJei(int mode, boolean bottler, ItemStack catalyst, IDrawable icon,
                        long bucketVolume) implements IRecipeCategory<MachineCannerJei.Display> {
    private static final Identifier GUI = Identifier.fromNamespaceAndPath("ic2","textures/gui/guicanner.png");
    private static final Identifier BOTTLER = Identifier.fromNamespaceAndPath("ic2","textures/gui/guibottler.png");
    record Display(ItemStack input, ItemStack output, String inlet, int consumed, String outlet, int produced) {}

    static IRecipeType<Display> type(int mode) {
        return type(mode,false);
    }
    static IRecipeType<Display> type(int mode, boolean bottler) {
        String id = switch (mode) {
            case EMPTY -> bottler ? "fluid_bottler_empty" : "canner_empty";
            case FILL -> bottler ? "fluid_bottler_fill" : "canner_fill";
            case ENRICH -> "canner_enrich";
            default -> throw new IllegalArgumentException("Unknown fluid operation");
        };
        return IRecipeType.create("ic2",id,Display.class);
    }

    private static ItemStack stack(String name, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse(name)).orElseThrow(),count);
    }

    private static ItemStack portable(String name, int amount) {
        var item = stack(name,1);
        if (amount > 0) CustomData.update(DataComponents.CUSTOM_DATA,item,tag -> {
            if (name.equals("ic2:foam_sprayer")) tag.putInt("ic2Foam",amount/100);
            else tag.putInt("ic2Tank",amount);
        });
        return item;
    }

    List<Display> displays() {
        List<Display> rows = new ArrayList<>();
        if (mode == ENRICH) {
            for (var r : MachineCanner.ENRICHMENTS) rows.add(new Display(stack(r.additive(),r.count()),
                    ItemStack.EMPTY,r.input(),r.inputAmount(),r.product(),BUCKET));
            return rows;
        }
        FluidContainers.CELLS.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            String filled = entry.getKey(), fluid = entry.getValue();
            String empty = filled.endsWith("_bucket") ? "minecraft:bucket" : "ic2:fluid_cell";
            rows.add(mode == EMPTY ? new Display(stack(filled,1),stack(empty,1),"",0,fluid,BUCKET)
                    : new Display(stack(empty,1),stack(filled,1),fluid,BUCKET,"",0));
        });
        // Show a complete drain or the final filling pass of a multi-bucket pack.
        PORTABLES.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            var tank = entry.getValue();
            String name = entry.getKey();
            int amount = Math.min(CAPACITY,tank.capacity());
            rows.add(mode == EMPTY ? new Display(portable(name,amount),portable(name,0),"",0,tank.fluid(),amount)
                    : new Display(portable(name,tank.capacity()-amount),portable(name,tank.capacity()),tank.fluid(),amount,"",0));
        });
        return rows;
    }

    @Override public IRecipeType<Display> getRecipeType() { return type(mode,bottler); }
    @Override public Component getTitle() {
        return bottler ? catalyst.getHoverName() : Component.translatable("gui.ic2.canner.mode."+mode);
    }
    @Override public IDrawable getIcon() { return icon; }
    @Override public int getWidth() { return 142; }
    @Override public int getHeight() { return bottler ? 78 : 104; }

    private void indexFluid(IRecipeLayoutBuilder builder, RecipeIngredientRole role, String fluid, int amount) {
        if (amount == 0) return;
        BuiltInRegistries.FLUID.getOptional(Identifier.parse(fluid)).ifPresent(value ->
                builder.addInvisibleIngredients(role).add(value,bucketVolume * amount / BUCKET));
    }

    @Override public void setRecipe(IRecipeLayoutBuilder builder, Display recipe, IFocusGroup focuses) {
        indexFluid(builder,RecipeIngredientRole.INPUT,recipe.inlet,recipe.consumed);
        indexFluid(builder,RecipeIngredientRole.OUTPUT,recipe.outlet,recipe.produced);
        if (bottler) {
            builder.addInputSlot(27,mode == EMPTY ? 5 : 42).add(recipe.input);
            builder.addOutputSlot(100,23).add(recipe.output);
            return;
        }
        if (mode == ENRICH) {
            builder.addInputSlot(63,28).add(recipe.input);
            // JEI can find a tank recipe by the corresponding cell without implying a mandatory cell input.
            FluidContainers.CELLS.forEach((id,fluid) -> {
                if (fluid.equals(recipe.outlet)) builder.addInvisibleIngredients(RecipeIngredientRole.OUTPUT).add(stack(id,1));
                if (fluid.equals(recipe.inlet)) builder.addInvisibleIngredients(RecipeIngredientRole.INPUT).add(stack(id,1));
            });
        } else {
            builder.addInputSlot(24,1).add(recipe.input);
            builder.addOutputSlot(102,1).add(recipe.output);
        }
    }

    @Override public void draw(Display r, IRecipeSlotsView view, GuiGraphicsExtractor g, double x, double y) {
        var mc = Minecraft.getInstance();
        long time = mc.level == null ? 0 : mc.level.getGameTime();
        if (bottler) {
            // GuiBottler is cropped at (40,30). Both directions share the central 8 B tank.
            g.blit(GuiPipeline.TEXTURED,BOTTLER,23,0,40,30,96,63,256,256);
            int progress = 1+(int)(time%50)*15/49;
            g.blit(GuiPipeline.TEXTURED,BOTTLER,44,mode == EMPTY ? 6 : 43,198,0,progress,13,256,256);
            g.blit(GuiPipeline.TEXTURED,BOTTLER,82,25,198,0,progress,13,256,256);
            MachineTank.draw(g,61,4,mode == EMPTY ? r.outlet : r.inlet,r.consumed+r.produced);
            g.text(mc.font,(r.consumed+r.produced)+" mB",22,67,0xff404040,false);
            g.text(mc.font,"200 EU",87,67,0xff404040,false);
            return;
        }
        // Crop the same 98x82 central panel used by GuiCanner. Player inventory and upgrades are omitted.
        g.blit(GuiPipeline.TEXTURED,GUI,22,0,39,16,98,82,256,256);
        if (mode != ENRICH) g.blit(GuiPipeline.TEXTURED,GUI,54,27,196,0,26,18,256,256);
        if (mode == EMPTY) g.blit(GuiPipeline.TEXTURED,GUI,42,37,3,4,9,18,256,256);
        if (mode == FILL) g.blit(GuiPipeline.TEXTURED,GUI,82,37,3,4,18,23,256,256);
        g.blit(GuiPipeline.TEXTURED,GUI,46,65,176,18+mode*14,50,14,256,256);
        g.blit(GuiPipeline.TEXTURED,GUI,57,6,233,0,1+(int)(time%66)*22/65,14,256,256);
        MachineTank.draw(g,22,26,r.inlet,r.consumed);
        MachineTank.draw(g,100,26,r.outlet,r.produced);
        if (r.consumed > 0) g.text(mc.font,r.consumed+" mB",11,85,0xff404040,false);
        if (r.produced > 0) g.text(mc.font,r.produced+" mB",89,85,0xff404040,false);
        g.text(mc.font,"800 EU",53,95,0xff404040,false);
    }

    @Override public void getTooltip(ITooltipBuilder tip, Display r, IRecipeSlotsView slots, double x, double y) {
        if (bottler) {
            if (x >= 61 && x < 81 && y >= 4 && y < 59)
                tip.add(MachineTank.name(mode == EMPTY ? r.outlet : r.inlet));
            return;
        }
        if (y < 26 || y >= 81) return;
        if (x >= 22 && x < 42 && r.consumed > 0) tip.add(MachineTank.name(r.inlet));
        if (x >= 100 && x < 120 && r.produced > 0) tip.add(MachineTank.name(r.outlet));
    }
}
