package ic2.port.client;

import ic2.port.logic.Recipes;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.gui.handlers.IGuiClickableArea;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.recipe.types.IRecipeType;

/** Loaded only through the JEI plugin. Keep the base screen usable without JEI. */
final class MachineRecipeLinks implements IGuiContainerHandler<MachineScreen> {
    private final Map<String, IRecipeType<Recipes.Recipe>> machines = Recipes.all().stream()
            .map(Recipes.Recipe::machine).distinct().collect(Collectors.toUnmodifiableMap(
                    id -> id, id -> IRecipeType.create("ic2",id,Recipes.Recipe.class)));

    @Override public Collection<IGuiClickableArea> getGuiClickableAreas(MachineScreen screen, double x, double y) {
        var menu = screen.getMenu();
        if (menu.name.equals("fluid_bottler")) {
            var drain = MachineCannerJei.type(1,true);
            var fill = MachineCannerJei.type(2,true);
            return List.of(IGuiClickableArea.createBasic(61,36,16,13,drain),
                    IGuiClickableArea.createBasic(61,73,16,13,fill),
                    IGuiClickableArea.createBasic(99,55,16,13,drain,fill));
        }
        if (menu.name.equals("metal_former"))
            return List.of(IGuiClickableArea.createBasic(52,39,46,9,machines.get(menu.name)));
        if (menu.name.equals("canner")) {
            int mode = menu.value(5);
            IRecipeType<?> type = mode >= 1 && mode <= 3 ? MachineCannerJei.type(mode) : machines.get(menu.name);
            return List.of(IGuiClickableArea.createBasic(74,22,23,14,type));
        }
        var areas = new ArrayList<IGuiClickableArea>();
        for (var w : menu.layout.widgets()) {
            if (!w.type().equals("button")) continue;
            if (w.event().equals("minecraft.smelting")) {
                areas.add(IGuiClickableArea.createBasic(w.x(),w.y(),w.width(),w.height(),
                        machines.get("electric_furnace"),RecipeTypes.SMELTING));
                continue;
            }
            IRecipeType<?> category = switch (w.event()) {
                case "minecraft.fuel" -> RecipeTypes.SMELTING_FUEL;
                case "solid_canner" -> IRecipeType.create("ic2","solid_canner",Recipes.Recipe.class);
                default -> machines.get(w.event());
            };
            if (category != null) areas.add(IGuiClickableArea.createBasic(w.x(),w.y(),w.width(),w.height(),category));
        }
        return areas;
    }
}
