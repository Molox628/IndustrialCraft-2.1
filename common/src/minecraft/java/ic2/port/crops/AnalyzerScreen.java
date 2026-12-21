package ic2.port.crops;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import ic2.port.handheld.HandheldScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

final class AnalyzerScreen extends HandheldScreen<AnalyzerMenu> {
    private static final Identifier PANEL = Identifier.fromNamespaceAndPath("ic2", "textures/gui/guicropnalyzer.png");
    private static final String[] TIERS = {"0", "I", "II", "III", "IV", "V", "VI", "VII", "VIII",
            "IX", "X", "XI", "XII", "XIII", "XIV", "XV", "XVI"};

    AnalyzerScreen(AnalyzerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 223);
    }
    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        g.blit(GuiPipeline.TEXTURED, PANEL, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
    }
    private void line(GuiGraphicsExtractor g, Component text, int x, int y, int maximum, int color) {
        text(g, x, y, maximum, text, color);
    }
    private void stat(GuiGraphicsExtractor g, String id, int value, int y, int color) {
        line(g, Component.translatable("crop.ic2." + id), 118, y, 50, color);
        line(g, Component.literal(Integer.toString(value)), 118, y + 13, 50, color);
    }
    @Override protected void extractLabels(GuiGraphicsExtractor g) {
        line(g, title, 74, 11, 75, 0xff000000);
        emptySlotHint(g, 0, "seed");
        emptySlotHint(g, 1, "result");
        emptySlotHint(g, 2, "power");
        var seed = SeedBag.read(menu.getSlot(1).getItem());
        if (seed == null) return;
        var card = seed.crop();
        line(g, Component.translatable("crop.ic2." + (seed.scan() == 0 ? "unknown" : card.id())), 8, 37, 102, -1);
        if (seed.scan() < 2) return;
        line(g, Component.translatable("crop.ic2.tier", TIERS[card.tier]), 8, 50, 102, -1);
        line(g, Component.translatable("crop.ic2.discovered"), 8, 73, 102, -1);
        line(g, Component.literal(card.discoveredBy()), 8, 86, 102, -1);
        if (seed.scan() < 3) return;
        line(g, Component.literal(card.description(0)), 8, 109, 102, -1);
        line(g, Component.literal(card.description(1)), 8, 122, 102, -1);
        if (seed.scan() < 4) return;
        stat(g, "growth", seed.growth(), 37, 0xff000000 | 11403055);
        stat(g, "gain", seed.gain(), 73, 0xff000000 | 15649024);
        stat(g, "resistance", seed.resistance(), 109, 0xff000000 | 52945);
    }
}
