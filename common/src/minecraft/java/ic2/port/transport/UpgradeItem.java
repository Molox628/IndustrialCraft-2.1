package ic2.port.transport;

import java.util.ArrayList;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** Ordinary, advanced and liquid upgrades share the 1.12.2 face selector. */
final class UpgradeItem extends Item {
    final boolean advanced, pull, fluid;

    UpgradeItem(Properties properties, String id) {
        super(properties);
        advanced = id.startsWith("advanced_");
        pull = id.endsWith("pulling_upgrade");
        fluid = id.startsWith("fluid_");
    }

    private Component direction(int dir) {
        return Component.translatable("gui.ic2.upgrade." + (pull ? "pulling" : "ejector"),
                Component.translatable("gui.ic2.upgrade." + UpgradeHints.side(dir)));
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var side = context.getClickedFace();
        var stack = context.getItemInHand();
        if (player == null || player.isSpectator() || !player.isAlive() || !level.isLoaded(pos)
                || !player.isWithinBlockInteractionRange(pos, 1) || !level.mayInteract(player, pos)
                || !player.mayUseItemAt(pos, side, stack)) return InteractionResult.PASS;
        if (!level.isClientSide()) {
            int dir = UpgradeRules.toggleFace(Upgrades.direction(stack), side.get3DDataValue() + 1);
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
                if (dir == 0) tag.remove("dir");
                else tag.putByte("dir", (byte)dir);
            });
            var old = stack.getOrDefault(DataComponents.CUSTOM_MODEL_DATA, CustomModelData.EMPTY);
            var floats = new ArrayList<>(old.floats());
            if (floats.isEmpty()) floats.add((float)dir);
            else floats.set(0, (float)dir);
            if (dir == 0 && floats.size() == 1) floats.clear();
            var model = new CustomModelData(floats, old.flags(), old.strings(), old.colors());
            if (model.equals(CustomModelData.EMPTY)) stack.remove(DataComponents.CUSTOM_MODEL_DATA);
            else stack.set(DataComponents.CUSTOM_MODEL_DATA, model);
            player.getInventory().setChanged();
            player.sendOverlayMessage(direction(dir));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!advanced || player.isSpectator() || !player.isAlive()) return InteractionResult.PASS;
        if (player instanceof ServerPlayer user) AdvancedMenu.open(user, hand, 0);
        return InteractionResult.SUCCESS;
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                          Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(direction(Upgrades.direction(stack)));
    }
}
