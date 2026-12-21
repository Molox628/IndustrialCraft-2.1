package ic2.port.rotors;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

/** Both turbine panels have a single slot above two 143 × 13 readouts. */
final class RotorScreen extends AbstractContainerScreen<RotorMenu> {
    private static final int DISPLAY = 0xff20eb3e;
    private final Identifier background;
    private final String prefix;

    RotorScreen(RotorMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 166);
        String type = menu.water ? "water" : "wind";
        background = Identifier.fromNamespaceAndPath("ic2", "textures/gui/gui" + type + "kineticgenerator.png");
        prefix = "rotor.ic2." + type + ".gui.";
    }

    private MutableComponent label(String key, Object... values) {
        return Component.translatable(prefix + key, values);
    }

    private void line(GuiGraphicsExtractor g, Component text, int x, int y, int maxWidth, int color) {
        int width = font.width(text);
        if (width <= maxWidth) {
            g.text(font, text, x, y, color, false);
        } else {
            // Some localized strings are wider than the physical display.
            g.pose().pushMatrix();
            g.pose().translate(x, y);
            g.pose().scale((float) maxWidth / width, 1);
            g.text(font, text, 0, 0, color, false);
            g.pose().popMatrix();
        }
    }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {
        line(g, title, Math.max(8, (imageWidth - font.width(title)) / 2), 6, 160, 0xff404040);
        var stack = menu.getSlot(RotorMenu.ROTOR).getItem();
        var rotor = RotorEntity.accepted(stack, menu.water);
        if (menu.water && menu.condition() == Rotor.Status.BIOME) {
            line(g, label("wrongbiome1"), 38, 52, 119, DISPLAY);
            line(g, label("wrongbiome2"), 45, 69, 112, DISPLAY);
        } else if (rotor == null || menu.condition() == Rotor.Status.MISSING) {
            line(g, label("rotormiss"), menu.water ? 27 : 21, menu.water ? 52 : 51, menu.water ? 130 : 136, DISPLAY);
        } else if (menu.condition() == Rotor.Status.BLOCKED || menu.water && menu.condition() == Rotor.Status.OVERLAP) {
            line(g, label("rotorspace"), menu.water ? 20 : 21, menu.water ? 52 : 51, 136, DISPLAY);
        } else if (menu.condition() == Rotor.Status.OVERLAP || menu.condition() == Rotor.Status.WEAK) {
            line(g, label("windweak1"), 21, 51, 136, DISPLAY);
            line(g, label("windweak2"), 21, 69, 136, DISPLAY);
        } else {
            line(g, label("output", menu.output()), menu.water ? 55 : 21, menu.water ? 52 : 51,
                    menu.water ? 102 : 136, DISPLAY);
            var health = label("rotorhealth", rotor.health(stack.getDamageValue()));
            line(g, menu.water ? health : health.append(" %"), menu.water ? 46 : 21, menu.water ? 70 : 69,
                    menu.water ? 111 : 136, DISPLAY);
        }
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        g.blit(GuiPipeline.TEXTURED, background, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
        if (menu.condition() == Rotor.Status.OVERLOADED) {
            for (int x : new int[]{44, 102}) {
                g.blit(GuiPipeline.TEXTURED, background, leftPos + x, topPos + 20, 176, 0, 30, 26, 256, 256);
                if (isHovering(x, 20, 30, 26, g.mouseX(), g.mouseY())) {
                    g.setComponentTooltipForNextFrame(font, List.of(Component.translatable("rotor.ic2.wind.error.overload"),
                            Component.translatable("rotor.ic2.wind.error.overload2")), g.mouseX(), g.mouseY());
                }
            }
        }
        var rotor = RotorEntity.accepted(menu.getSlot(RotorMenu.ROTOR).getItem(), menu.water);
        if (rotor != null && menu.condition() != Rotor.Status.BIOME
                && isHovering(16, 47, 145, 33, g.mouseX(), g.mouseY())) {
            var detail = menu.water ? Component.translatable(menu.river() ? "rotor.ic2.river" : "rotor.ic2.ocean")
                    : Component.literal(menu.wind() + " MCW");
            int diameter = menu.river() ? rotor.diameter(Rotor.Flow.RIVER) : rotor.diameter;
            g.setTooltipForNextFrame(detail.append(" · Ø " + diameter + " · " + menu.output() + " kU/t"),
                    g.mouseX(), g.mouseY());
        }
    }
}
