package ic2.port.client;

import ic2.port.logic.MachineCanner;
import ic2.port.transport.TankSprites;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Original IC2 gauge background, filling and scale overlay. */
public final class MachineTank {
    private static final Identifier COMMON = Identifier.fromNamespaceAndPath("ic2","textures/gui/common.png");

    public static Component name(String fluid) {
        var id = Identifier.tryParse(fluid);
        if (fluid.isEmpty() || id == null) return Component.translatable("gui.ic2.canner.unknown");
        if (!MachineCanner.FLUIDS.contains(fluid)) return Component.translatableWithFallback(id.toLanguageKey("fluid"),fluid);
        return Component.translatable((id.getNamespace().equals("minecraft") ? "block.minecraft." : "gui.ic2.canner.fluid.")
                +id.getPath());
    }

    public static void drawFluid(GuiGraphicsExtractor g, int x, int y, int width, int height, String fluid) {
        TankSprites.draw(g,fluid,1000,x,y,width,height);
    }

    public static void drawColumn(GuiGraphicsExtractor g,int x,int bottom,int width,int height,
                                  String fluid,int amount,int capacity) {
        float fill=height*Math.clamp((float)amount / Math.max(1,capacity),0f,1f);
        TankSprites.drawColumn(g,fluid,amount,x,bottom,width,fill);
    }

    public static void draw(GuiGraphicsExtractor g, int x, int y, String fluid, int amount) {
        draw(g,x,y,fluid,amount,MachineCanner.CAPACITY);
    }

    public static void draw(GuiGraphicsExtractor g, int x, int y, String fluid, int amount, int capacity) {
        g.blit(GuiPipeline.TEXTURED,COMMON,x,y,amount == 0 ? 70 : 6,100,20,55,256,256);
        if (amount <= 0) return;
        drawColumn(g,x+4,y+51,12,47,fluid,amount,capacity);
        g.blit(GuiPipeline.TEXTURED,COMMON,x,y,38,100,20,55,256,256);
    }

    private MachineTank() {}
}
