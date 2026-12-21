package ic2.port.client;

import ic2.port.devices.Electrolysis;
import ic2.port.devices.KilnCycle;
import ic2.port.devices.LiquidExchange;
import ic2.port.logic.FluidContainers;
import ic2.port.reactor.HeatExchangerEntity;
import java.util.Collection;
import java.util.List;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.handlers.IGuiClickableArea;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static ic2.port.devices.DeviceLayout.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

/** JEI alone loads these classes. Expose actual fluids and convert mB to the loader's native units. */
record DeviceJei(String machine,ItemStack catalyst,IDrawable icon,long bucket) implements IRecipeCategory<DeviceJei.Display> {
    record Display(String input,String output,int amount) {}
    private static final Identifier COMMON=texture("common");
    private static final Identifier ELECTROLYZER_TEXTURE=texture("guielectrolyzer");
    private static Identifier texture(String file) {
        return Identifier.fromNamespaceAndPath("ic2","textures/gui/"+file+".png");
    }
    private static IRecipeType<Display> type(String name) { return IRecipeType.create("ic2",name,Display.class); }
    @Override public IRecipeType<Display> getRecipeType() { return type(machine); }
    @Override public Component getTitle() { return catalyst.getHoverName(); }
    @Override public IDrawable getIcon() { return icon; }
    @Override public int getWidth() { return 152; }
    @Override public int getHeight() { return machine.equals(ELECTROLYZER) ? 81 : 44; }

    List<Display> displays() {
        return switch (machine) {
            case ELECTROLYZER -> List.of(new Display(Electrolysis.INPUT,Electrolysis.DOWN,Electrolysis.WATER));
            case KILN -> List.of(new Display(KilnCycle.COAL,"ic2:coke",KilnCycle.creosote(true)),
                    new Display(KilnCycle.LOG,"minecraft:charcoal",KilnCycle.creosote(false)));
            case EXCHANGER -> LiquidExchange.PRODUCTS.keySet().stream().sorted()
                    .map(fluid->new Display(fluid,LiquidExchange.PRODUCTS.get(fluid),1)).toList();
            default -> List.of();
        };
    }

    private void fluid(IRecipeLayoutBuilder builder,RecipeIngredientRole role,String id,int mb,int x,int y) {
        long amount=bucket*mb/1000;
        var fluid=BuiltInRegistries.FLUID.getOptional(Identifier.parse(id)).orElseThrow();
        builder.addSlot(role,x,y).setFluidRenderer(amount,false,16,16).add(fluid,amount);
        FluidContainers.CELLS.forEach((item,key)->{
            if (key.equals(id)) BuiltInRegistries.ITEM.getOptional(Identifier.parse(item))
                    .ifPresent(value->builder.addInvisibleIngredients(role).add(value));
        });
    }

    @Override public void setRecipe(IRecipeLayoutBuilder builder,Display r,IFocusGroup focuses) {
        switch (machine) {
            case ELECTROLYZER -> {
                fluid(builder,INPUT,r.input,r.amount,68,1);
                fluid(builder,OUTPUT,r.output,Electrolysis.HYDROGEN,47,46);
                fluid(builder,OUTPUT,Electrolysis.UP,Electrolysis.OXYGEN,89,46);
            }
            case KILN -> {
                var input=builder.addInputSlot(9,5).setStandardSlotBackground();
                if (r.input.equals(KilnCycle.COAL)) input.add(Items.COAL);
                else input.addItemStacks(BuiltInRegistries.ITEM.get(ItemTags.LOGS).stream()
                        .flatMap(tag->tag.stream()).map(holder->new ItemStack(holder.value())).toList());
                builder.addOutputSlot(80,5).setStandardSlotBackground()
                        .add(BuiltInRegistries.ITEM.getOptional(Identifier.parse(r.output)).orElseThrow());
                fluid(builder,OUTPUT,"ic2:creosote",r.amount,119,5);
            }
            case EXCHANGER -> {
                fluid(builder,INPUT,r.input,r.amount,14,5);
                int conductors=Math.ceilDiv(HeatExchangerEntity.huPerMb(r.input),LiquidExchange.CONDUCTOR_HU);
                var conductor=BuiltInRegistries.ITEM.getOptional(Identifier.parse("ic2:heat_conductor")).orElseThrow();
                builder.addSlot(CRAFTING_STATION,68,5).setStandardSlotBackground()
                        .add(new ItemStack(conductor,Math.clamp(conductors,1,LiquidExchange.CONDUCTORS)));
                fluid(builder,OUTPUT,r.output,r.amount,122,5);
            }
        }
    }

    private void slot(GuiGraphicsExtractor g,int x,int y) {
        g.blit(GuiPipeline.TEXTURED,COMMON,x,y,8,160,18,18,256,256);
    }

    @Override public void draw(Display r,IRecipeSlotsView view,GuiGraphicsExtractor g,double x,double y) {
        var mc=Minecraft.getInstance();
        var font=mc.font;
        int ink=0xff404040;
        long time=mc.level==null ? 0 : mc.level.getGameTime();
        switch (machine) {
            case ELECTROLYZER -> {
                g.blit(GuiPipeline.TEXTURED,ELECTROLYZER_TEXTURE,23,0,34,16,106,63,256,256);
                slot(g,67,0);
                for (int i=0; i<5; i++) slot(g,25+i*21,45);
                g.blit(GuiPipeline.TEXTURED,COMMON,49,20,1,232,54,1+(int)(time%100)*22/99,256,256);
                g.blit(GuiPipeline.TEXTURED,COMMON,4,27,96,64,16,16,256,256);
                int bolt=13-(int)(time%300)*13/299;
                if (bolt>0) g.blit(GuiPipeline.TEXTURED,COMMON,8,41-bolt,116,78-bolt,7,bolt,256,256);
                g.text(font,r.amount+" mB",91,5,ink,false);
                g.text(font,"↓ "+Electrolysis.HYDROGEN+" mB",4,68,ink,false);
                g.text(font,"↑ "+Electrolysis.OXYGEN+" mB",106,68,ink,false);
                g.text(font,""+Electrolysis.COST*Electrolysis.DURATION+" EU",56,68,ink,false);
            }
            case KILN -> {
                slot(g,118,4);
                g.text(font,"→",49,9,ink,false);
                g.text(font,KilnCycle.DURATION+" t",3,31,ink,false);
                g.text(font,r.amount+" mB",105,31,ink,false);
            }
            case EXCHANGER -> {
                slot(g,13,4);
                slot(g,121,4);
                g.text(font,"→",44,9,ink,false);
                g.text(font,"→",99,9,ink,false);
                g.text(font,r.amount+" mB",9,31,ink,false);
                g.text(font,HeatExchangerEntity.huPerMb(r.input)+" HU",61,31,ink,false);
                g.text(font,r.amount+" mB",117,31,ink,false);
            }
        }
    }

    static final class Links implements IGuiContainerHandler<DeviceScreen> {
        @Override public Collection<IGuiClickableArea> getGuiClickableAreas(DeviceScreen panel,double x,double y) {
            return switch (panel.getMenu().layout.name()) {
                case ELECTROLYZER -> List.of(IGuiClickableArea.createBasic(39,36,96,23,type(ELECTROLYZER)));
                case EXCHANGER -> List.of(IGuiClickableArea.createBasic(20,28,138,13,type(EXCHANGER)));
                case KILN -> List.of(IGuiClickableArea.createBasic(71,35,16,16,type(KILN),RecipeTypes.SMELTING));
                default -> List.of();
            };
        }
    }
}
