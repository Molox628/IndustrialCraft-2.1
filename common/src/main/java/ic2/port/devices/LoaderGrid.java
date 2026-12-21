package ic2.port.devices;

import java.util.Arrays;
import java.util.function.BiConsumer;

/** The original chunk loader has an editable 9×9 map with an unremovable center and a 25 chunk ticket. */
public final class LoaderGrid {
    public static final int RANGE=4, SIZE=9, LIMIT=25, LEFT=25, TOP=16, CELL=16;
    private static final int CENTER=40, CHECKS=81;
    private static final long FRACTION=1_000_000;
    private final int[] masks={0,1<<(CENTER-32),0};
    private int owed;

    public static int index(int x,int z) {
        return x<-RANGE || x>RANGE || z<-RANGE || z>RANGE ? -1 : x+RANGE+(z+RANGE)*SIZE;
    }
    public static int event(int x,int z) {
        return index(x,z)<0 ? -1 : (x+8)|((z+8)<<4);
    }
    public static int hit(int x,int y) {
        if (x<=LEFT || x>LEFT+SIZE*CELL || y<=TOP || y>TOP+SIZE*CELL) return -1;
        return event((x-LEFT-1)/CELL-RANGE,(y-TOP-1)/CELL-RANGE);
    }
    public static int decode(int event) {
        return event<0 || event>255 ? -1 : index((event&15)-8,(event>>>4)-8);
    }
    public static boolean bit(int i,int word) { return i>=0 && i<CHECKS && (word&(1<<(i&31)))!=0; }
    public boolean selected(int x,int z) {
        int i=index(x,z);
        return i>=0 && bit(i,masks[i>>5]);
    }
    public boolean toggle(int event) {
        int i=decode(event);
        if (i<0 || i==CENTER || !bit(i,masks[i>>5]) && size()>=LIMIT) return false;
        masks[i>>5]^=1<<(i&31);
        return true;
    }
    public int size() { return Integer.bitCount(masks[0])+Integer.bitCount(masks[1])+Integer.bitCount(masks[2]); }
    public int mask(int word) { return masks[word]; }
    public int[] snapshot() { return masks.clone(); }
    public int owed() { return owed; }
    public void each(BiConsumer<Integer,Integer> selection) {
        for (int z=-RANGE; z<=RANGE; z++)
            for (int x=-RANGE; x<=RANGE; x++) if (selected(x,z)) selection.accept(x,z);
    }

    /** Import old square radii. Bound invalid masks even if they come from the operator's data command. */
    public void restore(int radius,int[] saved,int previous) {
        Arrays.fill(masks,0);
        masks[1]=1<<(CENTER-32);
        owed=Math.clamp(previous,0,(int)FRACTION-1);
        int legacy=Math.clamp(radius,0,2);
        for (int i=0; i<CHECKS && size()<LIMIT; i++) {
            if (i==CENTER) continue;
            int x=i%SIZE-RANGE, z=i/SIZE-RANGE;
            boolean on=saved.length==3 ? bit(i,saved[i>>5]) : Math.abs(x)<=legacy && Math.abs(z)<=legacy;
            if (on) toggle(event(x,z));
        }
    }

    /** Preserve the fractional cost of balance/euPerChunk while using the integer EU network. */
    public int payment(int available,double euPerChunk) {
        if (available<0 || !Double.isFinite(euPerChunk) || euPerChunk<0 || euPerChunk>Integer.MAX_VALUE) return -1;
        long total=owed+size()*Math.round(euPerChunk*FRACTION);
        if (total>available*FRACTION) return -1;
        owed=(int)(total%FRACTION);
        return (int)(total/FRACTION);
    }
}
