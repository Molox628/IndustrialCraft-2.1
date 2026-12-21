package ic2.port.equipment;

import ic2.api.energy.ElectricDevice;
import ic2.port.MachineContainers;
import ic2.port.energy.EnergizedItem;
import ic2.port.fluids.NativeCells;
import ic2.port.fluids.UniversalCell;
import ic2.port.logic.MachineCanner;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;

/** GuiOverlayer's 71 x 69 panel followed by the main hand and off hand. */
final class EquipmentHud {
    private static final Identifier BACKGROUND = EquipmentContent.id("textures/gui/guioverlay.png");
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    static void render(GuiGraphicsExtractor graphics, DeltaTracker time) {
        var client = Minecraft.getInstance();
        Player player = client.player;
        if (player == null || player.isSpectator() || !player.isAlive() || client.gui.hud.isHidden()) return;
        var helmet = player.getItemBySlot(EquipmentSlot.HEAD);
        if (!(helmet.getItem() instanceof Wearables armor) || !armor.gear.vision() || !armor.gear.suit()
                || EnergizedItem.charge(helmet) == 0) return;
        var display = Wearables.display(helmet);
        if (display == ControlInput.Display.DISABLED) return;
        graphics.blit(GuiPipeline.TEXTURED, BACKGROUND, 0, 0, 0, 0, 71, 69, 256, 256);
        for (int i = 0; i < SLOTS.length; i++) {
            var stack = player.getItemBySlot(SLOTS[i]);
            if (stack.isEmpty()) continue;
            int amount = percent(stack);
            if (amount < 0) continue;
            graphics.item(stack, 5, 4 + 16 * i);
            graphics.text(client.font, amount + "%", 25, i == 3 ? 56 : 9 + 16 * i, -1, false);
            if (i == 0 && ChargedGear.mode(stack) == 1) icon(graphics, "nightvision_goggles", 4);
            // GuiOverlayer reads this optional display marker independently of hasIC2Jetpack.
            if (i == 1 && data(stack).getBooleanOr("jetpack", false)) {
                boolean hover = data(stack).getBooleanOr("hoverMode", false);
                icon(graphics, hover ? "jetpack_electric" : "jetpack", 20);
            }
        }
        if (display == ControlInput.Display.BASIC) return;
        var flag = display == ControlInput.Display.ADVANCED ? TooltipFlag.ADVANCED : TooltipFlag.NORMAL;
        int next = hand(graphics, player, player.getMainHandItem(), 83, flag);
        hand(graphics, player, player.getOffhandItem(), next, flag);
    }

    private static void icon(GuiGraphicsExtractor graphics, String id, int y) {
        BuiltInRegistries.ITEM.getOptional(EquipmentContent.id(id))
                .ifPresent(item -> graphics.item(new ItemStack(item), 50, y));
    }

    private static net.minecraft.nbt.CompoundTag data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    private static int percent(ItemStack stack) {
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        var tank = MachineCanner.PORTABLES.get(id);
        if (tank != null) return HudReadout.percent(MachineContainers.portableAmount(id, stack), tank.capacity());
        var device = stack.getItem() instanceof ElectricDevice own ? own : null;
        if (device != null && device.capacity() > 0)
            return HudReadout.percent(EnergizedItem.charge(stack), device.capacity());
        if (stack.isDamageableItem())
            return HudReadout.percent(stack.getMaxDamage() - stack.getDamageValue(), stack.getMaxDamage());
        return -1;
    }

    private static Component fluid(String id, int amount) {
        if (id == null || amount <= 0) return Component.translatable("ic2.cell.empty");
        var name = Component.translatable((id.startsWith("ic2:") ? "fluid." : "block.") + id.replace(':', '.'));
        return Component.translatable("ic2.cell.contents", name, amount);
    }

    /** IItemHudInfo provides a compact summary even in advanced mode. Keep full tooltips for other items. */
    private static List<Component> details(ItemStack stack, Player player, TooltipFlag flag) {
        Identifier key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (key.getNamespace().equals("ic2")) {
            String name = key.getPath();
            if (stack.getItem() instanceof ElectricDevice cell) {
                if (name.equals("single_use_battery")) return List.of(Component.literal(cell.capacity() + " EU"));
                var energy = Component.literal(HudReadout.charge(EnergizedItem.charge(stack), cell.capacity()));
                if (!(stack.getItem() instanceof ChargedGear tool) || tool.gear.scannerRadius() > 0
                        || tool.gear == Gear.ELECTRIC_WRENCH || tool.gear == Gear.NIGHTVISION_GOGGLES)
                    return List.of(energy);
                var tier = Component.translatable("ic2.hud.power_tier", cell.tier());
                if (tool.gear == Gear.MINING_LASER)
                    return List.of(energy, tier, Component.translatable("ic2.hud.mode", MiningLaser.setting(stack)));
                return List.of(energy, tier);
            }
            var tank = MachineCanner.PORTABLES.get(key.toString());
            if (tank != null)
                return List.of(fluid(tank.fluid(), Math.min(tank.capacity(), MachineContainers.portableAmount(key.toString(), stack))));
            if (name.endsWith("_cell")) {
                var state = NativeCells.resolve().read(stack);
                if (state != null) return List.of(UniversalCell.contents(state.fluid(),state.amount()));
            }
            if (name.equals("forge_hammer") || name.equals("cutter"))
                return List.of(Component.translatable("ic2.hud.uses_left", stack.getMaxDamage() - stack.getDamageValue()));
            if (name.endsWith("_upgrade")) return List.of(Component.translatable("ic2.hud.upgrade"));
        }
        var lines = stack.getTooltipLines(Item.TooltipContext.of(player.level()), player, flag);
        return lines.isEmpty() ? lines : lines.subList(1, lines.size());
    }

    private static int hand(GuiGraphicsExtractor graphics, Player player, ItemStack stack, int y, TooltipFlag flag) {
        if (stack.isEmpty() || y >= graphics.guiHeight()) return y;
        var font = Minecraft.getInstance().font;
        graphics.item(stack, 5, y - 9);
        graphics.text(font, stack.getHoverName(), 30, y - 5, -1, false);
        int width = Math.max(1, graphics.guiWidth() - 16);
        for (var line : details(stack, player, flag)) {
            if (y + 22 >= graphics.guiHeight()) break;
            if (font.width(line) <= width) graphics.text(font, line, 8, y += 14, -1, false);
            else for (var part : font.split(line, width)) {
                if (y + 22 >= graphics.guiHeight()) return graphics.guiHeight();
                graphics.text(font, part, 8, y += 14, -1, false);
            }
        }
        return y + 22;
    }

    private EquipmentHud() {}
}
