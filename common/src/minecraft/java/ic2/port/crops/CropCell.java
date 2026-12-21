package ic2.port.crops;

import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;

/**
 * A partially drained universal cell never has a full-cell ID. Recipes and whole-bucket
 * automation therefore cannot consume its contents as 1000 mB. Only the amount is mutable.
 */
public final class CropCell extends Item {
    static final String WATER = "minecraft:water", WEED_EX = "ic2:weed_ex";
    private static final String AMOUNT = "ic2CropMb";
    private final String fluid;

    CropCell(Properties properties, String fluid) {
        super(properties.stacksTo(1));
        this.fluid = fluid;
    }

    public static String fluid(ItemStack stack) {
        if (stack.getItem() instanceof CropCell cell) return cell.fluid;
        return switch (CropContent.key(stack)) {
            case "ic2:water_cell" -> WATER;
            case "ic2:weed_ex_cell" -> WEED_EX;
            default -> "";
        };
    }

    public static int amount(ItemStack stack) {
        if (!(stack.getItem() instanceof CropCell)) return fluid(stack).isEmpty() ? 0 : 1000;
        if (stack.getCount() != 1) return 0;
        int amount = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getIntOr(AMOUNT, 0);
        return amount > 0 && amount < 1000 ? amount : 0;
    }

    public static ItemStack withAmount(ItemStack source, int mb) {
        if (mb < 0 || mb > 1000 || fluid(source).isEmpty()) throw new IllegalArgumentException();
        String full = WATER.equals(fluid(source)) ? "water_cell" : "weed_ex_cell";
        String id = mb == 0 ? "fluid_cell" : mb == 1000 ? full : "partial_" + full;
        var replacement = source.transmuteCopy(CropContent.stack("ic2:" + id, 1).getItem(), 1);
        CustomData.update(DataComponents.CUSTOM_DATA, replacement, tag -> {
            if (mb == 0 || mb == 1000) tag.remove(AMOUNT);
            else tag.putInt(AMOUNT, mb);
        });
        return replacement;
    }

    static boolean apply(Plot plot, Player player, InteractionHand hand, ItemStack stack) {
        int amount = amount(stack);
        if (amount == 0 || player.getItemInHand(hand) != stack || stack.getCount() > stack.getMaxStackSize()) return false;
        boolean water = WATER.equals(fluid(stack));
        int used = Math.min(amount, water ? plot.waterSpace() : plot.weedExSpace(true));
        if (used == 0) return false;
        if (!player.hasInfiniteMaterials()) {
            var result = withAmount(stack, amount - used);
            var inventory = player.getInventory();
            if (stack.getCount() > 1 && inventory.getFreeSlot() < 0 && inventory.getSlotWithRemainingSpace(result) < 0)
                return false;
            player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, result));
        }
        if (water) plot.hydrate(used);
        else plot.weedEx(used, true);
        return true;
    }

    @Override public Component getName(ItemStack stack) { return Component.translatable("item.ic2.fluid_cell"); }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                          Consumer<Component> tooltip, TooltipFlag flag) {
        String key = WATER.equals(fluid) ? "block.minecraft.water" : "fluid.ic2.weed_ex";
        tooltip.accept(Component.translatable("ic2.cell.contents", Component.translatable(key), amount(stack)));
    }
}
