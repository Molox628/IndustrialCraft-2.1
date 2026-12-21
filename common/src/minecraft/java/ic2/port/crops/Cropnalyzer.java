package ic2.port.crops;

import ic2.port.energy.ChargeBar;
import ic2.port.handheld.HandheldContent;
import ic2.api.energy.ElectricDevice;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.component.ItemContainerContents;
import ic2.port.energy.EnergizedItem;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/** Right-click opens the seed analyzer. Right-click a planted crop to inspect its state. */
final class Cropnalyzer extends Item implements ElectricDevice {
    Cropnalyzer(Properties properties) { super(properties.rarity(Rarity.UNCOMMON).component(DataComponents.CONTAINER, ItemContainerContents.EMPTY)); }
    @Override public int tier() { return 2; }
    @Override public int capacity() { return 100000; }
    @Override public int transferLimit() { return 128; }
    @Override public boolean isBarVisible(ItemStack stack) { return EnergizedItem.charge(stack) < capacity(); }
    @Override public int getBarWidth(ItemStack stack) { return ChargeBar.width(EnergizedItem.charge(stack),capacity()); }
    @Override public int getBarColor(ItemStack stack) { return ChargeBar.color(EnergizedItem.charge(stack),capacity()); }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                         Consumer<Component> tooltip, TooltipFlag flag) {
        if (flag.isAdvanced()) tooltip.accept(Component.translatable("crop.ic2.hint"));
    }
    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer server && !player.isSpectator())
            HandheldContent.open(server, hand, false, AnalyzerMenu::new);
        return InteractionResult.SUCCESS;
    }
}
