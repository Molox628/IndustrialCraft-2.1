package ic2.port;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import ic2.port.audio.AudioContent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** ItemTinCan fills missing hunger in one use, provided every empty tin can be returned. */
public final class CannedFood extends Item {
    CannedFood(Properties properties) { super(properties); }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (level.isClientSide()) return player.getFoodData().needsFood() ? InteractionResult.SUCCESS : InteractionResult.PASS;
        return feed(player,held) ? InteractionResult.SUCCESS_SERVER : InteractionResult.PASS;
    }

    public static boolean feed(Player player, ItemStack held) {
        Level level = player.level();
        if (level.isClientSide() || !(held.getItem() instanceof CannedFood)) return false;
        int amount = Math.min(held.getCount(), 20 - player.getFoodData().getFoodLevel());
        if (amount <= 0) return false;
        var tin = BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("ic2", "tin_can")).orElseThrow();
        var returns = new ItemStack(tin, amount);
        int space = 0;
        for (var slot : player.getInventory().getNonEquipmentItems()) {
            // ItemTinCan checks capacity before consuming, even when the held stack would be exhausted.
            if (slot.isEmpty()) space += returns.getMaxStackSize();
            else if (ItemStack.isSameItemSameComponents(slot, returns)) space += slot.getMaxStackSize() - slot.getCount();
            if (space >= amount) break;
        }
        if (space < amount) return false;
        held.shrink(amount);
        player.getFoodData().eat(amount, amount);
        player.getInventory().add(returns);
        AudioContent.play(level, player.blockPosition(), "Tools/eat.ogg");
        return true;
    }
}
