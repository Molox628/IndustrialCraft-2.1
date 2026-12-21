package ic2.port.energy;

import dev.architectury.registry.client.gui.MenuScreenRegistry;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import ic2.port.client.IndustrialScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Original GUIElectricBlock, GUIChargepadBlock and GUITransfomer artwork and hit boxes. */
public final class StorageScreen extends IndustrialScreen<StorageMenu> {
    private static final Identifier COMMON = texture("common");
    private static final int INK = 0xff404040;
    private final Identifier panel;
    private final ItemStack icon;
    private final Button[] buttons;
    private int lastMode = -1;

    private static Identifier texture(String id) {
        return Identifier.fromNamespaceAndPath("ic2", "textures/gui/" + id + ".png");
    }

    public static void register() {
        StorageMenu.type.listen(type -> MenuScreenRegistry.registerScreenFactory(type, StorageScreen::new));
    }

    private StorageScreen(StorageMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, menu.layout.height);
        panel = texture(menu.layout.transformer ? "guitransfomer" : menu.layout.pad ? "guichargepadblock" : "guielectricblock");
        icon = menu.layout.transformer
                ? new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("ic2", "wrench")))
                : new ItemStack(Items.REDSTONE);
        buttons = new Button[menu.layout.transformer ? 3 : 1];
    }

    @Override protected void init() {
        super.init();
        if (menu.layout.transformer) {
            for (int i = 0; i < buttons.length; i++) {
                final int id = i;
                buttons[i] = addRenderableWidget(Button.builder(Component.translatable(menu.layout.modeKey(i)),
                        button -> request(id)).bounds(leftPos + 7, topPos + 65 + 20 * i, 144, 20).build());
            }
        } else {
            buttons[0] = addRenderableWidget(new RedstoneButton());
        }
        lastMode = -1;
        refresh();
    }

    private final class RedstoneButton extends Button {
        RedstoneButton() {
            super(leftPos + 152, topPos + 4, 20, 20, Component.empty(), button -> request(0), DEFAULT_NARRATION);
        }
        @Override protected void extractContents(GuiGraphicsExtractor g) {
            extractDefaultSprite(g);
            g.item(icon, getX() + 2, getY() + 2);
        }
    }

    private void request(int button) {
        if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
    }

    private void refresh() {
        for (var button : buttons) button.active = minecraft.player != null && !minecraft.player.isSpectator();
        if (!menu.layout.transformer && lastMode != menu.mode()) {
            lastMode = menu.mode();
            var text = Component.translatable(menu.layout.modeKey(lastMode));
            buttons[0].setMessage(text);
            buttons[0].setTooltip(Tooltip.create(text));
        }
    }

    @Override protected void containerTick() { super.containerTick(); refresh(); }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {
        int max = menu.layout.transformer ? 166 : 124;
        String text = title.getString();
        if (font.width(text) > max) text = font.plainSubstrByWidth(text, max - font.width("…")) + "…";
        g.text(font, text, (imageWidth - font.width(text)) / 2, 6, INK, false);
    }

    private void tip(GuiGraphicsExtractor g, int x, int y, int width, int height, Component text) {
        if (isHovering(x, y, width, height, g.mouseX(), g.mouseY()))
            g.setTooltipForNextFrame(text, g.mouseX(), g.mouseY());
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        g.blit(GuiPipeline.TEXTURED, panel, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
        if (font.width(title) > (menu.layout.transformer ? 166 : 124)) tip(g, 7, 4, 144, 11, title);
        if (menu.layout.transformer) transformer(g);
        else storage(g);
    }

    private void storage(GuiGraphicsExtractor g) {
        int eu = menu.energy(), capacity = menu.layout.capacity;
        int width = Math.clamp(Math.round(24.0 * eu / capacity), 0, 24);
        g.blit(GuiPipeline.TEXTURED, COMMON, leftPos+75, topPos+27, 128, 0, 32, 32, 256, 256);
        if (width > 0) g.blit(GuiPipeline.TEXTURED, COMMON, leftPos+79, topPos+38, 132, 43, width, 9, 256, 256);
        g.text(font, Component.translatable("gui.ic2.storage.level"), leftPos+79, topPos+25, INK, false);
        g.text(font, " " + eu, leftPos+110, topPos+35, INK, false);
        g.text(font, "/" + capacity, leftPos+110, topPos+45, INK, false);
        if (!menu.layout.pad) {
            g.text(font, Component.translatable("gui.ic2.armor"), leftPos+8, topPos+73, INK, false);
            g.text(font, Component.translatable("gui.ic2.storage.output", (double)menu.layout.packet()), leftPos+85, topPos+60, INK, false);
        }
        tip(g, 75, 35, 32, 16, Component.literal(eu + " / " + capacity + " EU"));
        for (int i = 0; i < 2; i++) {
            if (!menu.getSlot(menu.slots.size() - 2 + i).hasItem())
                tip(g, 56, 17 + 36*i, 16, 16, Component.translatable(i == 0 ? "gui.ic2.slot.charge" : "gui.ic2.slot.discharge"));
        }
    }

    private void transformer(GuiGraphicsExtractor g) {
        boolean up = menu.active();
        int low = menu.layout.packet(), high = 4 * low;
        // 1.12.2 displays the winding ratings in a fixed order. The tooltip describes actual packet flow.
        int output = up ? high : low, input = up ? low : high;
        g.text(font, Component.translatable("gui.ic2.transformer.output"), leftPos+6, topPos+30, INK, false);
        g.text(font, Component.translatable("gui.ic2.transformer.input"), leftPos+6, topPos+43, INK, false);
        g.text(font, Component.translatable("gui.ic2.storage.unit", (double)low), leftPos+52, topPos+30, 0xff20eb3e, false);
        g.text(font, Component.translatable("gui.ic2.storage.unit", (double)high), leftPos+52, topPos+45, 0xff20eb3e, false);
        g.item(icon, leftPos+152, topPos+67+20*menu.mode());
        tip(g, 46, 25, 122, 31, Component.translatable(up ? "gui.ic2.transformer.up" : "gui.ic2.transformer.down",
                up ? 4 : 1, input, up ? 1 : 4, output));
        tip(g, 152, 67+20*menu.mode(), 16, 16, Component.translatable(menu.layout.modeKey(menu.mode())));
    }
}
