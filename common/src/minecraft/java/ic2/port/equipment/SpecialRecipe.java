package ic2.port.equipment;

import com.mojang.serialization.MapCodec;
import dev.architectury.registry.registries.DeferredRegister;
import java.util.Locale;
import java.util.function.Function;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/** Recipes whose result depends on the components of the exact stacks in the grid. */
final class SpecialRecipe extends CustomRecipe {
    private final Function<CraftingInput, ItemStack> craft;
    private final RecipeSerializer<SpecialRecipe> serializer;

    private SpecialRecipe(Function<CraftingInput, ItemStack> craft) {
        this.craft = craft;
        serializer = new RecipeSerializer<>(MapCodec.unit(this), StreamCodec.unit(this));
    }

    static void register() {
        var serializers = DeferredRegister.create("ic2", Registries.RECIPE_SERIALIZER);
        for (var rule : SpecialCrafting.Repair.values())
            serializers.register("special/repair_" + rule.name().toLowerCase(Locale.ROOT),
                    () -> new SpecialRecipe(grid -> repair(grid, rule)).serializer);
        serializers.register("special/dye_quantum", () -> new SpecialRecipe(SpecialRecipe::dye).serializer);
        serializers.register("special/attach_jetpack", () -> new SpecialRecipe(JetpackAttachment::assemble).serializer);
        serializers.register("special/foreign_copper", () -> new SpecialRecipe(SpecialRecipe::copperBlock).serializer);
        serializers.register("cell_shaped", () -> CellRecipe.SHAPED);
        serializers.register("cell_shapeless", () -> CellRecipe.SHAPELESS);
        serializers.register();
    }

    @Override public boolean matches(CraftingInput grid, Level level) { return !assemble(grid).isEmpty(); }
    @Override public ItemStack assemble(CraftingInput grid) { return craft.apply(grid); }
    @Override public RecipeSerializer<SpecialRecipe> getSerializer() { return serializer; }

    private static final TagKey<Item> COPPER_INGOTS = TagKey.create(Registries.ITEM,EquipmentContent.id("recipe_ore/ingot_copper"));

    /** Recipe 90. Vanilla keeps sole ownership of the ordinary nine-ingot craft. */
    private static ItemStack copperBlock(CraftingInput grid) {
        if (grid.width()!=3 || grid.height()!=3 || grid.ingredientCount()!=9) return ItemStack.EMPTY;
        boolean external=false;
        for (ItemStack stack : grid.items()) {
            if (!stack.is(COPPER_INGOTS)) return ItemStack.EMPTY;
            if (!stack.is(Items.COPPER_INGOT)) external=true;
        }
        return external ? new ItemStack(Items.COPPER_BLOCK.weathering().unaffected()) : ItemStack.EMPTY;
    }

    private static ItemStack repair(CraftingInput grid, SpecialCrafting.Repair rule) {
        if (grid.ingredientCount() < 2) return ItemStack.EMPTY;
        var ingredient = rule == SpecialCrafting.Repair.LZH_LAPIS ? Items.LAPIS_LAZULI : Items.REDSTONE;
        var part = EquipmentContent.id(rule.part);
        ItemStack target = ItemStack.EMPTY;
        int occupied = 0;
        for (ItemStack stack : grid.items()) {
            if (stack.isEmpty()) continue;
            if (stack.is(ingredient)) occupied++;
            else if (target.isEmpty() && part.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) target = stack;
            else return ItemStack.EMPTY;
        }
        if (target.isEmpty() || occupied == 0) return ItemStack.EMPTY;
        ItemStack result = target.copyWithCount(1);
        result.setDamageValue(rule.remainingDamage(target.getDamageValue(), occupied));
        return result;
    }

    private static DyeColor color(ItemStack stack) {
        // Four 1.12 dyes have since been split from their raw ingredients.
        if (stack.is(Items.LAPIS_LAZULI)) return DyeColor.BLUE;
        if (stack.is(Items.BONE_MEAL)) return DyeColor.WHITE;
        if (stack.is(Items.INK_SAC)) return DyeColor.BLACK;
        if (stack.is(Items.COCOA_BEANS)) return DyeColor.BROWN;
        return stack.get(DataComponents.DYE);
    }

    private static ItemStack dye(CraftingInput grid) {
        ItemStack target = ItemStack.EMPTY;
        var mix = new SpecialCrafting.Colors();
        for (ItemStack stack : grid.items()) {
            if (stack.isEmpty()) continue;
            if (stack.getItem() instanceof Wearables armor && armor.gear.suit() && armor.gear.tier() == 4) {
                if (!target.isEmpty()) return ItemStack.EMPTY;
                target = stack;
            } else {
                DyeColor dye = color(stack);
                if (dye == null) return ItemStack.EMPTY;
                mix.add(SpecialCrafting.dye(dye.getId()));
            }
        }
        if (target.isEmpty()) return ItemStack.EMPTY;
        var previous = target.get(DataComponents.DYED_COLOR);
        if (mix.empty() && previous == null) return ItemStack.EMPTY;
        ItemStack result = target.copyWithCount(1);
        if (mix.empty()) {
            result.remove(DataComponents.DYED_COLOR);
        } else {
            if (previous != null) mix.add(previous.rgb());
            result.set(DataComponents.DYED_COLOR, new DyedItemColor(mix.result()));
        }
        return result;
    }
}
