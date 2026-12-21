package ic2.port.client;

import ic2.port.assets.LegacyAssets;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

/** Uses only vanilla UI and hand-drawn primitives, even when every IC2 sprite is missing. */
public final class AssetSetupScreen extends Screen {
    private static final int HEIGHT = 208;
    private static final int GOLD = 0xffffc450, WHITE = 0xfff5f7f9, DIM = 0xffb6c4d2;
    private final TitleScreen parent;
    private Button retry;
    private int left, top, span;

    AssetSetupScreen(TitleScreen parent) {
        super(label("title"));
        this.parent = parent;
    }

    private static Component label(String key) { return Component.translatable("ic2.setup." + key); }

    @Override public Component getNarrationMessage() {
        return title.copy().append(". ").append(ClientAssets.message()).append(". ")
                .append(label("step1")).append(" ").append(LegacyAssets.FILENAME).append(". ")
                .append(label("step2")).append(" ").append(label("hint"));
    }

    @Override protected void init() {
        span = Math.min(342, width - 12);
        left = (width - span) / 2;
        top = (height - HEIGHT) / 2;
        int split = (span - 34) / 2;
        addRenderableWidget(Button.builder(label("download"), ConfirmLinkScreen.confirmLink(this, CurseForgeSource.PAGE))
                .bounds(left + 14, top + 148, split, 20).build());
        addRenderableWidget(Button.builder(label("folder"), button -> ClientAssets.folder())
                .bounds(left + 20 + split, top + 148, span - split - 34, 20).build());
        retry = addRenderableWidget(Button.builder(label("retry"), button -> {
            ClientAssets.retry();
            button.active = false;
        }).bounds(left + 14, top + 174, span - 112, 20).build());
        addRenderableWidget(Button.builder(label("later"), button -> onClose())
                .bounds(left + span - 92, top + 174, 78, 20).tooltip(label("later_hint")).build());
        tick();
    }

    @Override public void tick() {
        if (retry != null) retry.active = !ClientAssets.busy();
    }

    @Override public void onClose() {
        ClientAssets.later();
        finish();
    }

    void finish() { minecraft.gui.setScreen(parent); }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        extractPanorama(g);
        extractBlurredBackground(g);
        g.fillGradient(0, 0, width, height, 0x66071320, 0xb509111c);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        int x = left, y = top, right = x + span;
        g.fill(x + 3, y + 4, right + 3, y + HEIGHT + 4, 0x8510151c);
        g.fillGradient(x, y, right, y + HEIGHT, 0xff2a3846, 0xff161f2a);
        g.outline(x, y, span, HEIGHT, 0xff738491);
        g.fill(x + 1, y + 1, right - 1, y + 3, GOLD);
        g.fill(x + 1, y + 3, right - 1, y + 43, 0xff19232e);
        g.fill(x + 1, y + 43, right - 1, y + 44, 0xff465766);
        bolt(g, x + 13, y + 10);
        g.text(font, title, x + 46, y + 12, WHITE);
        g.text(font, "ic2.1  /  IC² 2.8.222-ex112", x + 46, y + 26, DIM, false);
        int color = ClientAssets.busy() ? 0xff85dfd0 : GOLD;
        g.fill(x + 14, y + 55, x + 19, y + 60, color);
        g.text(font, ClientAssets.message(), x + 25, y + 53, color, false);
        step(g, 1, 76, label("step1"), Component.literal(LegacyAssets.FILENAME));
        step(g, 2, 111, label("step2"), label("hint"));
        if (ClientAssets.busy()) {
            int range = span - 28;
            int start = (int) ((System.nanoTime() / 7_000_000L) % (range + 40)) - 40;
            g.fill(x + 14 + Math.max(0, start), y + 141, x + 14 + Math.min(range, start + 40), y + 143, color);
        }
        super.extractRenderState(g);
    }

    private void step(GuiGraphicsExtractor g, int number, int offset, Component line, Component extra) {
        int x = left + 14, y = top + offset;
        g.fill(x, y, x + 16, y + 16, 0xff101a24);
        g.outline(x, y, 16, 16, 0xff536579);
        g.centeredText(font, Integer.toString(number), x + 8, y + 4, GOLD);
        g.text(font, line, x + 24, y, WHITE);
        g.text(font, extra, x + 24, y + 13, DIM, false);
    }

    private static void bolt(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x, y, x + 25, y + 25, 0xff0f1821);
        g.outline(x, y, 25, 25, 0xff576676);
        for (int i = 0; i < 5; i++) {
            g.fill(x + 12 - i, y + 4 + i * 2, x + 18 - i, y + 6 + i * 2, GOLD);
            g.fill(x + 12 - i, y + 12 + i * 2, x + 18 - 2 * i, y + 14 + i * 2, GOLD);
        }
        g.fill(x + 7, y + 12, x + 18, y + 14, GOLD);
    }
}
