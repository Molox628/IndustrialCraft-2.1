package ic2.port.worldgen;

import java.util.List;
import java.util.Random;

/** Geometry and RNG consumption of the small WorldGenMinable deposits used by 1.12.2. */
public final class OreVeins {
    private OreVeins() {}

    @FunctionalInterface
    public interface Terrain {
        boolean replace(int x, int y, int z);
    }

    @FunctionalInterface
    public interface DepositTerrain {
        boolean replace(int index, int x, int y, int z);
    }

    /**
     * Own all writes in the receiving chunk. The +8 offset and maximum size of 40
     * bound a source's footprint to [0,32) in X and Z. Replaying its random stream
     * costs no neighboring chunk lookups and preserves Forge's X, Z, metal order
     * at crossings regardless of which terrain worker reaches a border first.
     */
    public static boolean populate(List<WorldRules.Deposit> deposits, long seed, int chunkX, int chunkZ,
                                   int seaLevel, int maxY, DepositTerrain terrain) {
        boolean changed=false;
        for (int dx=-1; dx<=0; dx++) for (int dz=-1; dz<=0; dz++) {
            for (int i=0; i<deposits.size(); i++) {
                int index=i;
                changed |= decorate(deposits.get(i),seed,chunkX+dx,chunkZ+dz,seaLevel,maxY,
                        (x,y,z) -> x>>4==chunkX && z>>4==chunkZ && terrain.replace(index,x,y,z));
            }
        }
        return changed;
    }

    public static boolean decorate(WorldRules.Deposit ore, long seed, int chunkX, int chunkZ,
                                   int seaLevel, int maxY, Terrain terrain) {
        if (!ore.active() || maxY < 1) return false;
        var band=ore.band(seaLevel,maxY);
        var random=ore.stream().random(seed,chunkX,chunkZ);
        int count=band.attempts(random);
        boolean changed=false;
        for (int i=0; i<count; i++) {
            int x=chunkX*16+8+random.nextInt(16);
            int z=chunkZ*16+8+random.nextInt(16);
            changed |= vein(random,x,band.height(random),z,ore.size(),maxY,terrain);
        }
        return changed;
    }

    private static boolean vein(Random random,int x,int y,int z,int size,int top,Terrain terrain) {
        // The line endpoints in the old generator were computed in float precision.
        float angle=random.nextFloat()*(float)Math.PI;
        float dx=sin(angle,0)*size/8f, dz=sin(angle,16384)*size/8f;
        double x0=x+dx, x1=x-dx, z0=z+dz, z1=z-dz;
        int y0=y+random.nextInt(3)-2, y1=y+random.nextInt(3)-2;
        boolean changed=false;
        for (int i=0; i<size; i++) {
            float t=i/(float)size;
            double radius=(1+(1f+sin((float)Math.PI*t,0))*random.nextDouble()*size/16)/2;
            changed |= sphere(x0+(x1-x0)*t, y0+(y1-y0)*(double)t, z0+(z1-z0)*t,radius,top,terrain);
        }
        return changed;
    }

    private static float sin(float angle, int offset) {
        // Preserve MathHelper's quantized index without keeping a second sine table.
        int index=(int)(angle*10430.378f+offset)&65535;
        return (float)Math.sin(index*(Math.PI/32768));
    }

    private static boolean sphere(double cx,double cy,double cz,double radius,int top,Terrain terrain) {
        boolean changed=false;
        // 1.12.2 ended at Y=0. Never move a vein down by the modern negative minimum build height.
        int bottom=Math.max(0,(int)Math.floor(cy-radius));
        int high=Math.min(top,(int)Math.floor(cy+radius));
        for (int x=(int)Math.floor(cx-radius); x<=cx+radius; x++) {
            double dx=(x+.5-cx)/radius;
            if (dx*dx>=1) continue;
            for (int y=bottom; y<=high; y++) {
                double dy=(y+.5-cy)/radius;
                double xy=dx*dx+dy*dy;
                if (xy>=1) continue;
                for (int z=(int)Math.floor(cz-radius); z<=cz+radius; z++) {
                    double dz=(z+.5-cz)/radius;
                    if (xy+dz*dz<1) changed |= terrain.replace(x,y,z);
                }
            }
        }
        return changed;
    }
}
