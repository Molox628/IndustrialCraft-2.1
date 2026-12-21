package ic2.port.explosion;

import java.util.BitSet;

/** IC2 world-space sampling. Coordinates are relative to neither spawn nor a fixed build height. */
public final class Blast {
    public enum Type { NORMAL, ELECTRICAL, HEAT, NUCLEAR }
    public static final double AIR = .5;
    public static final double STOP = Double.POSITIVE_INFINITY;
    public static final int MAX_POWER = 100;

    public static double absorption(Type type, boolean water, float resistance, boolean shield) {
        if (water && type != Type.NORMAL) return 1.5;
        if (!Float.isFinite(resistance) || resistance < 0) return STOP;
        double cost = .5 + ((resistance + 4f) * .3) * (type == Type.HEAT ? 6 : 1);
        // Unlisted, excessively resistant blocks survive but don't shield the area behind them.
        return cost > 1000 && !shield ? AIR : cost;
    }

    public interface Terrain { double cost(int x,int y,int z); }
    public interface Exposure { void hit(double x,double y,double z,int step,double remaining); }
    public interface Receiver { void block(int x,int y,int z,boolean noDrop); }

    private final double x, y, z, power;
    private final int minX, minZ, minY, maxY, side;
    private final BitSet[] touched, consumed;

    public Blast(double x,double y,double z,float power,int lower,int upper) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || !(power>0 && power<=MAX_POWER) || lower>upper)
            throw new IllegalArgumentException("Invalid blast bounds");
        this.x=x; this.y=y; this.z=z; this.power=power;
        int radius=(int)Math.ceil(power/.4);
        minX=(int)Math.floor(x)-radius;
        minZ=(int)Math.floor(z)-radius;
        side=radius*2+1;
        minY=Math.max(lower,(int)Math.floor(y)-radius);
        maxY=Math.min(upper,(int)Math.floor(y)+radius);
        touched=new BitSet[Math.max(0,maxY-minY+1)];
        consumed=new BitSet[touched.length];
    }

    /** Surface samples and the entity subgrid follow the two angular loops of 2.8.222. */
    public void trace(Terrain world, Exposure exposure) {
        int angles=(int)Math.ceil(Math.PI/Math.atan(1/(power/.4)));
        double[] sine=new double[angles], cosine=new double[angles];
        for(int i=0;i<angles;i++) {
            double theta=Math.PI/angles*i;
            sine[i]=Math.sin(theta);
            cosine[i]=Math.cos(theta);
        }
        for(int i=0;i<2*angles;i++) {
            double phi=(Math.PI*2)/angles*i;
            double dx=Math.cos(phi), dz=Math.sin(phi);
            for(int j=0;j<angles;j++) {
                ray(world, (i&7)==0 && (j&7)==0 ? exposure : null, sine[j]*dx,cosine[j],sine[j]*dz);
            }
        }
    }

    private void ray(Terrain world,Exposure exposure,double dx,double dy,double dz) {
        double u=x, v=y, w=z, remaining=power;
        for(int step=0;remaining>=AIR;step++,u+=dx,v+=dy,w+=dz) {
            int by=(int)Math.floor(v);
            if(by<minY || by>maxY) return;
            int bx=(int)Math.floor(u), bz=(int)Math.floor(w);
            double cost=world.cost(bx,by,bz);
            if(!(cost>=AIR && cost<=remaining)) return;
            if(cost>AIR) {
                int layer=by-minY;
                if(touched[layer]==null) {
                    touched[layer]=new BitSet();
                    consumed[layer]=new BitSet();
                }
                int column=(bz-minZ)*side+(bx-minX);
                touched[layer].set(column);
                if(remaining>8) consumed[layer].set(column);
            }
            if(exposure!=null && (step&7)==4) exposure.hit(u,v,w,step,remaining);
            // Legacy secondary rays start in this very block with only 0.4 times
            // its absorption. They terminate there before any mutation or hit.
            remaining-=cost;
        }
    }

    public boolean consumed(int x,int y,int z) {
        int column=x-minX, row=z-minZ;
        return column>=0 && column<side && row>=0 && row<side && y>=minY && y<=maxY
                && consumed[y-minY]!=null && consumed[y-minY].get(row*side+column);
    }

    /** Defer mutations until tracing finishes. Neighbor callbacks see the original Y, Z, X order. */
    public void forEach(Receiver receiver) {
        for(int i=0;i<touched.length;i++) {
            var bits=touched[i];
            if(bits==null) continue;
            for(int b=bits.nextSetBit(0);b>=0;b=bits.nextSetBit(b+1))
                receiver.block(minX+b%side,minY+i,minZ+b/side,consumed[i].get(b));
        }
    }
}
