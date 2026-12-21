package ic2.port.equipment;

import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.InteractionEvent;
import ic2.port.audio.AudioContent;
import ic2.port.mining.LaserLauncher;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;

import static ic2.port.equipment.LaserSetting.*;

public final class MiningLaser {
    /** Match ItemToolMiningLaser.onItemUseFirst, including targets that normally open a menu.
     * Sneak-clicks bypass this block hook and still go through ElectricTool.useOn. */
    public static void registerTargeting() {
        InteractionEvent.USE_ITEM_ON_BLOCK.register((level, player, hand, stack, state, hit) -> {
            // The NeoForge BLOCK phase passes a snapshot. Validate its components but debit the live hand.
            if (!(stack.getItem() instanceof ElectricTool tool) || tool.gear != Gear.MINING_LASER
                    || player == null || !ItemStack.matches(player.getItemInHand(hand), stack)) return EventResult.pass();
            return EventResult.fromMinecraft(onBlock(new UseOnContext(player, hand, hit)));
        });
    }

    private static LaserSetting mode(ItemStack stack) {
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return from(tag.getIntOr("ic2Mode", tag.getIntOr("laserSetting", 0)));
    }

    static Component setting(ItemStack stack) {
        return Component.translatable("ic2.laser." + mode(stack).ordinal());
    }

    static InteractionResult use(Player player, ItemStack stack) {
        LaserSetting mode = mode(stack);
        if (Controls.mode(player)) {
            if (!player.level().isClientSide()) {
                ChargedGear.mode(stack, mode.next().ordinal());
                player.sendOverlayMessage(Component.translatable("ic2.hud.mode", setting(stack)));
            }
            return InteractionResult.SUCCESS;
        }
        // ItemToolMiningLaser's air-use switch has no firing branch for either targeted mode.
        // The separate EU table nevertheless debits 7500 EU for an untargeted 3x3 click.
        if (mode.aimed()) {
            if (mode == THREE_BY_THREE && !player.level().isClientSide()
                    && !ChargedGear.useCharge(stack, 7500, player)) return InteractionResult.FAIL;
            return InteractionResult.PASS;
        }
        return fire(player, stack, mode, null);
    }

    static InteractionResult onBlock(UseOnContext context) {
        var stack = context.getItemInHand();
        var mode = mode(stack);
        var player = context.getPlayer();
        if (!mode.aimed() || player == null || Controls.mode(player)) return InteractionResult.PASS;
        if (mode == HORIZONTAL && LaserLauncher.vertical(player.getLookAngle())) {
            if (!player.level().isClientSide())
                player.sendOverlayMessage(Component.translatable("ic2.laser.steep"));
            return InteractionResult.FAIL;
        }
        return fire(player, stack, mode, context.getClickedPos());
    }

    private static InteractionResult fire(Player player, ItemStack stack, LaserSetting mode, BlockPos aim) {
        if (player.isSpectator() || !player.mayBuild() || !player.isAlive() || stack.getCount() != 1)
            return InteractionResult.FAIL;
        if (player.level().isClientSide()) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer server) || !ChargedGear.useCharge(stack, mode.cost, player))
            return InteractionResult.FAIL;
        if (LaserLauncher.launch(server, stack, mode, aim))
            AudioContent.laser(server.level(), player.blockPosition(), mode.ordinal());
        return InteractionResult.SUCCESS;
    }
    private MiningLaser() {}
}
