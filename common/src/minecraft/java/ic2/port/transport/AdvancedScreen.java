package ic2.port.transport;

import dev.architectury.networking.NetworkManager;
import dev.architectury.registry.client.gui.MenuScreenRegistry;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import ic2.port.client.IndustrialScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import static ic2.port.transport.AdvancedMenu.*;
import static ic2.port.transport.UpgradeRules.*;

/** Layout from guidef/advanced_upgrade.xml. The original development-only editors remain opt-in. */
public final class AdvancedScreen extends IndustrialScreen<AdvancedMenu> {
    private static final Identifier COMMON = Identifier.fromNamespaceAndPath("ic2", "textures/gui/common.png");
    private static final int INK = 0xff404040;
    private Button meta, energy, nbt, comparison, mainOperator, extraOperator;
    private NumberField normal, extra;

    public static void register() {
        TransportScreen.register();
        UpgradeTooltip.register();
        AdvancedContent.menu.listen(type -> MenuScreenRegistry.registerScreenFactory(type, AdvancedScreen::new));
    }

    private AdvancedScreen(AdvancedMenu menu, Inventory player, Component title) {
        super(menu, player, title, 176, 166);
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("gui.ic2.upgrade." + key, args);
    }

    private static String key(Enum<?> item) { return item.name().toLowerCase(Locale.ROOT); }

    private void send(int id) {
        if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    private final class Control extends Button.Plain {
        private final int reverse;

        Control(int x, int y, int w, int h, Component text, int action, int reverse) {
            super(leftPos+x, topPos+y, w, h, text, button -> send(action), DEFAULT_NARRATION);
            this.reverse = reverse;
        }

        @Override protected void extractContents(GuiGraphicsExtractor g) {
            int width = getWidth() - (getWidth() < 16 ? 2 : 6);
            var font = AdvancedScreen.this.font;
            if (font.width(getMessage()) <= width) {
                super.extractContents(g);
                return;
            }
            extractDefaultSprite(g);
            fit(g, getMessage(), getX() + getWidth() / 2, getY() + (getHeight() - font.lineHeight) / 2,
                    width, active ? 0xffffffff : 0xffa0a0a0, true);
        }

        @Override protected boolean isValidClickButton(MouseButtonInfo button) {
            return super.isValidClickButton(button) || reverse >= 0 && button.isRightMouse();
        }

        @Override public void onClick(MouseButtonEvent event, boolean doubleClick) {
            if (event.isRightMouse() && reverse >= 0) send(reverse);
            else super.onClick(event, doubleClick);
        }
    }

    private final class NumberField extends EditBox {
        private boolean changing;
        private final boolean second;
        private String last = "";

        NumberField(int x, boolean second) {
            super(AdvancedScreen.this.font, leftPos+x, topPos+43, 30, 15, label(menu.page == META ? "meta" : "energy"));
            this.second = second;
            setMaxLength(10);
            setResponder(this::update);
        }

        private void update(String text) {
            if (changing || text.equals(last)) return;
            try {
                int n = parseNumber(text);
                last = text;
                NetworkManager.sendToServer(new AdvancedContent.Edit(menu.containerId, second, n));
            } catch (NumberFormatException invalid) {
                setText(last);
            }
        }

        void setText(String text) {
            changing = true;
            last = text;
            setValue(text);
            changing = false;
        }

        void show(boolean enabled, int value) {
            setVisible(enabled);
            active = enabled;
            if (!enabled) setFocused(false);
            if (!isFocused()) setText(value < 0 ? "" : Integer.toString(value));
        }
    }

    @Override protected void init() {
        super.init();
        if (menu.page == MAIN) {
            meta = addRenderableWidget(new Control(10,18,50,20,label("meta"),META_TOGGLE,-1));
            energy = addRenderableWidget(new Control(10,40,50,20,label("energy"),ENERGY_TOGGLE,-1));
            if (menu.developer) {
                nbt = addRenderableWidget(new Control(10,62,50,20,label("nbt"),NBT_NEXT,NBT_PREV));
                addRenderableWidget(new Control(83,23,10,10,Component.literal("M"),EDIT_META,-1))
                        .setTooltip(Tooltip.create(label("configure", label("meta"))));
                addRenderableWidget(new Control(83,45,10,10,Component.literal("E"),EDIT_ENERGY,-1))
                        .setTooltip(Tooltip.create(label("configure", label("energy"))));
            }
        } else {
            addRenderableWidget(new Control(10,62,50,20,label("back"),BACK,-1));
            comparison = addRenderableWidget(new Control(10,25,75,15,Component.empty(),MODE_NEXT,MODE_PREV));
            mainOperator = addRenderableWidget(new Control(75,43,17,15,Component.empty(),OP_NEXT,OP_PREV));
            extraOperator = addRenderableWidget(new Control(105,43,17,15,Component.empty(),OTHER_OP,OTHER_OP));
            normal = addRenderableWidget(new NumberField(40, false));
            extra = addRenderableWidget(new NumberField(125, true));
        }
        updateControls();
    }

    private void updateControls() {
        if (menu.page == MAIN) {
            meta.setTooltip(Tooltip.create(label(key(menu.mode(META)) + ".desc", label("meta"))));
            energy.setTooltip(Tooltip.create(label(key(menu.mode(ENERGY)) + ".desc", label("energy"))));
            if (nbt != null) nbt.setTooltip(Tooltip.create(label(key(menu.nbt())).copy().append("\n")
                    .append(label(key(menu.nbt())+".desc", label("nbt")))));
        } else {
            var mode = menu.mode(menu.page);
            boolean range = mode == Mode.RANGE;
            boolean numeric = mode == Mode.COMPARISON || range;
            comparison.setMessage(label(key(mode)));
            comparison.setTooltip(Tooltip.create(label(key(mode)+".desc", label(menu.page == META ? "meta" : "energy"))));
            boolean second = false;
            for (var button : new Button[]{mainOperator, extraOperator}) {
                var op = menu.operator(second);
                button.setMessage(Component.literal(op.symbol));
                button.setTooltip(Tooltip.create(label(key(op))));
                button.setVisible(second ? range : numeric);
                second = true;
            }
            mainOperator.setX(leftPos + (range ? 60 : 75));
            normal.setX(leftPos + (range ? 25 : 40));
            normal.show(numeric && menu.ready(), menu.number(false));
            extra.show(range && menu.ready(), menu.number(true));
        }
    }

    @Override protected void containerTick() { super.containerTick(); updateControls(); }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {
        if (menu.page != MAIN) return;
        fit(g, title, 88, 7, 162, INK, false);
    }

    /** Keep the original labels at the current font height, including wider translations. */
    private void fit(GuiGraphicsExtractor g, Component text, int center, int y, int width, int color, boolean shadow) {
        int size = font.width(text);
        if (size <= width) {
            g.text(font, text, center - size / 2, y, color, shadow);
            return;
        }
        g.pose().pushMatrix();
        g.pose().translate(center - width / 2f, y);
        g.pose().scale((float)width / size, 1);
        g.text(font, text, 0, 0, color, shadow);
        g.pose().popMatrix();
    }

    private void blit(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, COMMON, leftPos+x, topPos+y, u, v, w, h, 256, 256);
    }

    private void mark(GuiGraphicsExtractor g, int y, boolean checked) {
        blit(g, 65, y, 192, 62, 14, 14);
        if (checked) blit(g, 65, y, 206, 62, 14, 14);
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        for (int y=-16; y<imageHeight+16;) {
            int h = y==imageHeight-16 ? 32 : Math.min(32,imageHeight-16-y);
            int v = y<0 ? 0 : y==imageHeight-16 ? 64 : 32;
            for (int x=-16; x<imageWidth+16;) {
                int w = x==imageWidth-16 ? 32 : Math.min(32,imageWidth-16-x);
                int u = x<0 ? 0 : x==imageWidth-16 ? 64 : 32;
                blit(g,x,y,u,v,w,h);
                x+=w;
            }
            y+=h;
        }
        for (var slot : menu.slots) blit(g, slot.x-1, slot.y-1, 103, 7, 18, 18);
        if (menu.page == MAIN) {
            mark(g, 21, menu.mode(META) != Mode.IGNORED);
            mark(g, 43, menu.mode(ENERGY) != Mode.IGNORED || menu.nbt() == Nbt.EXACT);
            mark(g, 65, menu.nbt() != Nbt.IGNORED);
            if (font.width(title) > 161 && isHovering(7, 5, 162, 12, g.mouseX(), g.mouseY()))
                g.setTooltipForNextFrame(title, g.mouseX(), g.mouseY());
            if (menu.invalid()) g.text(font, label("invalid"), leftPos+95, topPos+74, 0xffaa2020, false);
        } else if (menu.mode(menu.page) == Mode.COMPARISON || menu.mode(menu.page) == Mode.RANGE) {
            boolean range = menu.mode(menu.page) == Mode.RANGE;
            String text = label(menu.page == META ? "meta" : "energy").getString();
            if (range && font.width(text) > 22) text = menu.page == META ? "M" : "EU";
            g.text(font, text, leftPos + (range ? 80 : 100), topPos + 47, INK, false);
        }
    }
}
