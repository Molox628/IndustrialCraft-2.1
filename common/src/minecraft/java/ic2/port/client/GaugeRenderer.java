package ic2.port.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/** Clip the original 256 px sprite and its UVs at the same fraction. Keep partial GUI pixels
 * until Minecraft applies the selected GUI scale. The fixed edge of an upward fill is the bottom. */
public final class GaugeRenderer {
    private GaugeRenderer() {}

    public static void fill(GuiGraphicsExtractor g, Identifier texture, int x, int y, int u, int v,
                            int width, int height, int value, int maximum, boolean upward) {
        if (value <= 0 || maximum <= 0) return;
        float fraction = Math.min(1f, (float)value / maximum);
        float start = upward ? height * (1f - fraction) : 0;
        float end = upward ? width : width * fraction;
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x,y+start);
        pose.scale(upward ? 1f : fraction,upward ? fraction : 1f);
        g.blit(texture,0,0,width,height,u/256f,(u+end)/256f,(v+start)/256f,(v+height)/256f);
        pose.popMatrix();
    }
}
