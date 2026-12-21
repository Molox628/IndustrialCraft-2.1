package ic2.port.transport;

import dev.architectury.fluid.FluidStack;
import dev.architectury.hooks.client.fluid.ClientFluidStackHooks;
import ic2.port.fluids.FluidContent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/** Resolve each frame from the active atlas so resource-pack reloads cannot leave stale sprites. */
public final class TankSprites {
    public record Material(TextureAtlasSprite sprite, int tint) {}

    /** A storage-only add-on fluid may have no world texture. */
    public static Material resolve(Fluid fluid, DataComponentPatch components, int amountMb) {
        if (fluid == null || fluid == Fluids.EMPTY || amountMb <= 0) return null;
        var client = Minecraft.getInstance();
        var atlas = client.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        var kind = FluidContent.kind(fluid);
        TextureAtlasSprite sprite;
        int tint = -1;
        if (kind != null) {
            sprite = atlas.getSprite(Identifier.fromNamespaceAndPath("ic2",kind.texture(false)));
        } else if (fluid == Fluids.WATER || fluid == Fluids.LAVA) {
            boolean water = fluid == Fluids.WATER;
            sprite = atlas.getSprite(Identifier.withDefaultNamespace(water ? "block/water_still" : "block/lava_still"));
            if (water) tint = 0xff3f76e4;
        } else {
            var model = client.getModelManager().getFluidStateModelSet().get(fluid.defaultFluidState());
            sprite = model.stillMaterial().sprite();
            var stack = FluidStack.create(fluid,NativeTank.unitsPerMilliBucket(FluidStack.bucketAmount())*amountMb,components);
            if (sprite == atlas.missingSprite()) sprite = ClientFluidStackHooks.getStillTexture(stack);
            if (sprite == null || sprite == atlas.missingSprite()) return null;
            tint = ClientFluidStackHooks.getColor(stack);
            if ((tint & 0xff000000) == 0) tint |= 0xff000000;
        }
        return sprite == null || sprite == atlas.missingSprite() ? null : new Material(sprite,tint);
    }

    public static void draw(GuiGraphicsExtractor g, String id, int amountMb, int x, int y, int width, int height) {
        drawColumn(g,id,amountMb,x,y+height,width,height);
    }

    /** GuiIC2.drawSprite aligns to the bottom left, with a 16 GUI pixel tile independent of
     * resource resolution. Use the active atlas frame so the gauge animates with the world. */
    public static void drawColumn(GuiGraphicsExtractor g,String id,int amountMb,int x,int bottom,
                                  int width,float height) {
        if (id.isEmpty() || amountMb <= 0 || width <= 0 || height <= 0) return;
        var material = resolve(NativeTank.resolve(id),DataComponentPatch.EMPTY,amountMb);
        if (material == null) {
            g.fill(x,bottom-Math.round(height),x+width,bottom,0xff889299);
            return;
        }
        var sprite = material.sprite();
        // The blit overload with tint takes integral source spans. A common UV denominator
        // preserves subpixel cropping on the top tile, including at non-default GUI scales.
        int uv = 1 << 24;
        for (int dy=0; dy<height; dy+=16) {
            float h = Math.min(16f,height-dy);
            var pose = g.pose();
            pose.pushMatrix();
            pose.translate(x,bottom-dy-h);
            pose.scale(1f,h/16f);
            float v = sprite.getV(1f-h/16f);
            for (int dx=0; dx<width; dx+=16) {
                int w = Math.min(16,width-dx);
                g.blit(GuiPipeline.TEXTURED,sprite.atlasLocation(),dx,0,sprite.getU0()*uv,v*uv,w,16,
                        Math.round((sprite.getU(w/16f)-sprite.getU0())*uv),
                        Math.round((sprite.getV1()-v)*uv),uv,uv,material.tint());
            }
            pose.popMatrix();
        }
    }

    private TankSprites() {}
}
