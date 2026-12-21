package ic2.port.handheld;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

final class InstrumentScreen extends HandheldScreen<InstrumentMenu> {
    private static final int GREEN = 0xff20eb3e, RESULT = 0xff57c4da;
    private final Identifier panel;

    InstrumentScreen(InstrumentMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, menu.meter == null ? 230 : 217);
        panel = Identifier.fromNamespaceAndPath("ic2", "textures/gui/"
                + (menu.meter == null ? "guitoolscanner" : "guitooleumeter") + ".png");
    }
    private static Component label(String key, Object... arguments) {
        return Component.translatable("gui.ic2.meter." + key, arguments);
    }
    @Override protected void init() {
        super.init();
        if (menu.meter == null) return;
        for (var mode : MeterReadout.Mode.values()) {
            int i = mode.ordinal();
            var tooltip = Component.empty().append(label("switch")).append("\n").append(label(mode.suffix));
            addRenderableWidget(new Control(i, 112 + i % 2 * 20, 55 + i / 2 * 20, 20, 20, tooltip));
        }
        addRenderableWidget(new Control(MeterReadout.RESET, 26, 111, 58, 13, label("reset")));
    }
    private final class Control extends Button {
        Control(int id, int x, int y, int width, int height, Component text) {
            super(leftPos + x, topPos + y, width, height, text, button -> {
                if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
            }, DEFAULT_NARRATION);
            setTooltip(Tooltip.create(text));
        }
        @Override protected boolean isValidClickButton(MouseButtonInfo button) {
            return button.isLeftMouse() || button.isRightMouse();
        }
        @Override protected void extractContents(GuiGraphicsExtractor g) {
            if (isHovered() || isFocused())
                g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0x80ffffff);
        }
    }
    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        g.blit(GuiPipeline.TEXTURED, panel, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
        if (menu.meter != null)
            g.blit(GuiPipeline.TEXTURED, panel, leftPos + 112, topPos + 55, 176, menu.meter.mode().v, 40, 40, 256, 256);
    }
    @Override protected void extractLabels(GuiGraphicsExtractor g) {
        title(g);
        if (menu.meter == null) {
            text(g, 10, 20, 155, Component.translatable("gui.ic2.scan.found"), GREEN);
            for (int i = 0; i < OreScanner.LIMIT && menu.count(i) > 0; i++) {
                var item = menu.display(i);
                var result = Component.literal(menu.count(i) + "x ").append(item.getHoverName());
                text(g, 10, 34 + 11 * i, 122, result, RESULT);
                int x = 135 + (i % 2) * 15, y = 28 + 11 * i;
                g.fakeItem(item, x, y);
                hint(g, x, y, 16, 16, result);
            }
        } else {
            var reading = menu.meter;
            var unit = label(reading.mode() == MeterReadout.Mode.VOLTAGE ? "v" : "EUt");
            text(g, 115, 43, 44, label("mode"), GREEN);
            text(g, 15, 41, 80, label("avg"), GREEN);
            text(g, 15, 51, 80, Component.literal(MeterReadout.format(reading.average())).append(unit), GREEN);
            text(g, 15, 64, 80, label("max_min"), GREEN);
            text(g, 15, 74, 80, Component.literal(MeterReadout.format(reading.max())).append(unit), GREEN);
            text(g, 15, 84, 80, Component.literal(MeterReadout.format(reading.min())).append(unit), GREEN);
            text(g, 15, 100, 80, label("cycle", reading.seconds()), GREEN);
            text(g, 39, 114, 41, label("reset"), GREEN);
            text(g, 105, 100, 55, label(reading.mode().suffix), GREEN);
        }
    }
}
