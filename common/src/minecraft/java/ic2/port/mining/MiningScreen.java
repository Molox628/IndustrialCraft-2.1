package ic2.port.mining;

import ic2.port.client.MachineTank;
import ic2.port.logic.MachineCanner;
import java.util.ArrayList;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import ic2.port.client.IndustrialScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

import static ic2.port.mining.Mining.Machine.*;

/** GuiMiner and GuiAdvMiner use their original atlases. The pump follows its XML guidef. */
final class MiningScreen extends IndustrialScreen<MiningMenu> {
    private static final Identifier COMMON = texture("common"), INFO = texture("infobutton");
    private static final Identifier MINER_IMAGE = texture("guiminer"), ADVANCED_IMAGE = texture("guiadvminer");
    private static final Identifier PIPE_ARROW = texture("overlay/pump_arrow");
    private static final int INK = 0xff404040, GREEN = 0xff20eb3e;
    private final ArrayList<Control> controls = new ArrayList<>();

    MiningScreen(MiningMenu menu, Inventory player, Component title) {
        super(menu, player, title, 176, menu.layout.height());
    }
    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("ic2", "textures/gui/" + name + ".png");
    }
    @Override protected void init() {
        super.init();
        controls.clear();
        if (menu.layout.kind() == ADVANCED_MINER)
            for (int i = 0; i < MiningLayout.BUTTONS.size(); i++)
                controls.add(addRenderableWidget(new Control(i, MiningLayout.BUTTONS.get(i))));
    }
    @Override protected void containerTick() {
        super.containerTick();
        controls.forEach(Control::refresh);
    }

    private final class Control extends Button {
        private final int event;
        private final MiningLayout.Button placement;
        private int last = -1;

        Control(int event, MiningLayout.Button spec) {
            super(leftPos + spec.x(), topPos + spec.y(), spec.width(), 15, Component.empty(), button -> {
                if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, event);
            }, DEFAULT_NARRATION);
            this.event = event;
            this.placement = spec;
            refresh();
        }

        void refresh() {
            active = !menu.disabled() && menu.layout.canPress(event, menu.active())
                    && minecraft.player != null && !minecraft.player.isSpectator();
            if (last == menu.mode()) return;
            last = menu.mode();
            var state = Component.translatable((last & 2) != 0 ? "options.on" : "options.off");
            var description = Component.translatable("gui.ic2.mining.switch." + placement.name(), state);
            setMessage(description);
            setTooltip(Tooltip.create(description));
        }

        @Override protected void extractContents(GuiGraphicsExtractor g) {
            region(g, COMMON, placement.x(), placement.y(), placement.u(), placement.v(), getWidth(), getHeight());
            if (isHovered() || isFocused() || !active)
                g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), active ? 0x50ffffff : 0x55000000);
        }
    }

    private void label(GuiGraphicsExtractor g, Component text, int x, int y, int maximum) {
        int width = font.width(text);
        if (width <= maximum) {
            g.text(font, text, x, y, GREEN, false);
        } else {
            g.pose().pushMatrix();
            g.pose().translate(x, y);
            g.pose().scale((float)maximum / width, 1);
            g.text(font, text, 0, 0, GREEN, false);
            g.pose().popMatrix();
        }
    }
    @Override protected void extractLabels(GuiGraphicsExtractor g) {
        // Modern Cyrillic glyphs are wider. Reserve the 10px upgrade icon and its margin.
        int width = font.width(title);
        int visible = Math.min(width, imageWidth - 32);
        g.pose().pushMatrix();
        g.pose().translate((imageWidth - visible) / 2, 6);
        if (visible < width) g.pose().scale((float)visible / width, 1);
        g.text(font, title, 0, 0, INK, false);
        g.pose().popMatrix();
        if (menu.layout.kind() == PUMP) g.text(font, playerInventoryTitle, 8, 73, INK, false);
        if (menu.layout.kind() != ADVANCED_MINER) return;
        var mode = (menu.mode() & 1) == 0 ? "blacklist" : "whitelist";
        label(g, Component.translatable("gui.ic2.mining.mode." + mode), 40, 31, 80);
        if (menu.y() != 0)
            label(g, Component.translatable("gui.ic2.mining.info.minelevel", menu.x(), menu.z(), menu.y()), 28, 105, 101);
    }
    private void region(GuiGraphicsExtractor g, Identifier image, int x, int y, int u, int v, int w, int h) {
        if (w > 0 && h > 0) g.blit(GuiPipeline.TEXTURED, image, leftPos + x, topPos + y, u, v, w, h, 256, 256);
    }
    private boolean hovered(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        return isHovering(x, y, w, h, g.mouseX(), g.mouseY());
    }
    private void pump(GuiGraphicsExtractor g) {
        // The 96x96 panel has a transparent 16 px perimeter and tiled middle.
        for (int y = -16; y < imageHeight + 16;) {
            int h = y == imageHeight - 16 ? 32 : Math.min(32, imageHeight - 16 - y);
            int v = y < 0 ? 0 : y == imageHeight - 16 ? 64 : 32;
            for (int x = -16; x < imageWidth + 16;) {
                int w = x == imageWidth - 16 ? 32 : Math.min(32, imageWidth - 16 - x);
                region(g, COMMON, x, y, x < 0 ? 0 : x == imageWidth - 16 ? 64 : 32, v, w, h);
                x += w;
            }
            y += h;
        }
        for (var slot : menu.slots) region(g, COMMON, slot.x - 1, slot.y - 1, 103, 7, 18, 18);
        g.blit(GuiPipeline.TEXTURED, PIPE_ARROW, leftPos + 93, topPos + 36, 0, 0, 36, 13, 36, 13);
        region(g, COMMON, 31, 34, 160, 96, 32, 16);
        region(g, COMMON, 36, 34, 165, 112, scaled(menu.progress(), menu.ticks(), 22), 15);
        if (hovered(g, 36, 34, 22, 15))
            g.setTooltipForNextFrame(Component.literal(menu.progress() + " / " + menu.ticks() + " t"), g.mouseX(), g.mouseY());
        String fluid = menu.fluid();
        MachineTank.draw(g, leftPos + 70, topPos + 16, fluid, menu.amount(), PumpTank.CAPACITY);
        if (hovered(g, 70, 16, 20, 55)) {
            var lines = new ArrayList<Component>();
            if (menu.amount() > 0) {
                if (fluid.isEmpty() || MachineCanner.fluidCode(fluid) > 0) lines.add(MachineTank.name(fluid));
                else {
                    var id = Identifier.parse(fluid);
                    lines.add(Component.translatableWithFallback(id.toLanguageKey("fluid"), fluid));
                }
            }
            lines.add(Component.literal(menu.amount() + " / " + PumpTank.CAPACITY + " mB"));
            g.setComponentTooltipForNextFrame(font, lines, g.mouseX(), g.mouseY());
        }
    }

    private static int scaled(int value, int max, int size) {
        return max <= 0 ? 0 : Math.clamp((int)Math.round((double)value * size / max), 0, size);
    }
    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        if (menu.layout.kind() == PUMP) pump(g);
        else region(g, menu.layout.kind() == MINER ? MINER_IMAGE : ADVANCED_IMAGE, 0, 0, 0, 0, 176, imageHeight);
        int x = menu.layout.boltX(), y = menu.layout.boltY(), height = scaled(menu.energy(), menu.capacity(), 13);
        region(g, COMMON, x - 4, y - 1, 96, 64, 16, 16);
        region(g, COMMON, x, y + 13 - height, 116, 78 - height, 7, height);
        if (hovered(g, x - 4, y - 1, 16, 16))
            g.setTooltipForNextFrame(Component.literal(menu.energy() + " / " + menu.capacity() + " EU"), g.mouseX(), g.mouseY());
        region(g, INFO, 3, 3, 0, 0, 10, 10);
        if (hovered(g, 3, 3, 10, 10)) {
            var lines = new ArrayList<Component>();
            lines.add(Component.translatable("gui.ic2.compatible_upgrades"));
            for (var upgrade : menu.layout.upgrades()) lines.add(Component.translatable("item.ic2." + upgrade));
            g.setComponentTooltipForNextFrame(font, lines, g.mouseX(), g.mouseY());
        }
        for (var cell : menu.layout.cells()) {
            if (!hovered(g, cell.x(), cell.y(), 16, 16)) continue;
            int position = (menu.layout.playerFirst() ? 36 : 0) + menu.layout.cells().indexOf(cell);
            if (!menu.getSlot(position).hasItem())
                g.setTooltipForNextFrame(Component.translatable("gui.ic2.mining.slot." + cell.name()), g.mouseX(), g.mouseY());
        }
    }
}
