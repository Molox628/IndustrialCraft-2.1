package ic2.port.client;

import ic2.port.devices.DeviceMenu;
import ic2.port.devices.LoaderGrid;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import static ic2.port.devices.DeviceLayout.Field.*;
import static ic2.port.devices.LoaderGrid.*;

/** The chunk loader map uses only terrain already known to this client. Coalesce same-color map pixels. */
final class LoaderMap {
    private record Run(int x,int y,int width,int color) {}
    private final List<Run> rows=new ArrayList<>();
    private int centerX,centerZ;
    private long refreshed=Long.MIN_VALUE;
    private final DeviceMenu menu;
    LoaderMap(DeviceMenu menu) { this.menu=menu; }

    int selected() {
        return Integer.bitCount(menu.value(MAP0))+Integer.bitCount(menu.value(MAP1))+Integer.bitCount(menu.value(MAP2));
    }
    private boolean selected(int i) {
        return LoaderGrid.bit(i,menu.value(i<32 ? MAP0 : i<64 ? MAP1 : MAP2));
    }
    private void refresh(ClientLevel level) {
        refreshed=level.getGameTime();
        centerX=menu.value(CHUNK_X);
        centerZ=menu.value(CHUNK_Z);
        rows.clear();
        var pos=new BlockPos.MutableBlockPos();
        for (int dz=-RANGE; dz<=RANGE; dz++) for (int dx=-RANGE; dx<=RANGE; dx++) {
            int chunkX=centerX+dx,chunkZ=centerZ+dz;
            var chunk=level.getChunk(chunkX,chunkZ,ChunkStatus.FULL,false);
            if (chunk==null) continue;
            for (int z=0; z<CELL; z++) {
                int first=0, previous=0;
                for (int x=0; x<=CELL; x++) {
                    int color=0;
                    if (x<CELL) {
                        int worldX=(chunkX<<4)+x,worldZ=(chunkZ<<4)+z;
                        int y=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,worldX,worldZ);
                        pos.set(worldX,y,worldZ);
                        var state=chunk.getBlockState(pos);
                        color=state.getMapColor(level,pos).col|0xff000000;
                    }
                    if (color==previous) continue;
                    if (x>first && previous!=0xff000000)
                        rows.add(new Run((dx+RANGE)*CELL+first,(dz+RANGE)*CELL+z,x-first,previous));
                    first=x;
                    previous=color;
                }
            }
        }
    }

    void draw(GuiGraphicsExtractor g,ClientLevel level,int left,int top) {
        if (level==null) return;
        if (refreshed==Long.MIN_VALUE || refreshed+20<=level.getGameTime()
                || centerX!=menu.value(CHUNK_X) || centerZ!=menu.value(CHUNK_Z)) refresh(level);
        int x=left+LEFT,y=top+TOP;
        g.fill(x,y,x+CELL*SIZE,y+CELL*SIZE,0xff000000);
        for (var run : rows)
            g.fill(x+run.x,y+run.y,x+run.x+run.width,y+run.y+1,run.color);
        for (int i=0; i<SIZE*SIZE; i++) {
            int x0=x+i%SIZE*CELL,y0=y+i/SIZE*CELL;
            g.fill(x0,y0,x0+CELL,y0+CELL,selected(i) ? 0x3000ff00 : 0x30ff0000);
        }
        // Leave the terrain unobscured. The counter reports the center and total running cost.
        int mouseX=g.mouseX()-left,mouseY=g.mouseY()-top;
        if (mouseX>=8 && mouseX<LEFT && mouseY>=TOP && mouseY<TOP+18) {
            String cost=java.math.BigDecimal.valueOf(menu.value(PRICE),3).stripTrailingZeros().toPlainString();
            g.setTooltipForNextFrame(Component.translatable("gui.ic2.device.chunk",
                    centerX,centerZ,cost),g.mouseX(),g.mouseY());
        }
    }
}
