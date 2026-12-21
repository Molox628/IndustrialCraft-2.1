import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.Locale;
import javax.imageio.ImageIO;

/** Compare unmodified equipment screenshots at GUI scale 2. Text and world lighting are not equality tests. */
final class EquipmentDiff {
    private static final String[] FRAMES = {"nano-low","nano","quantum-low","quantum","diamond","attached",
            "goggles","shielded","pack-idle","pack-ready","mounted","marked"};
    private static final String[] SLOTS = {"head","chest","legs","feet"};
    private static BufferedImage read(Path path) throws Exception {
        var image = ImageIO.read(path.toFile());
        if (image == null) throw new IllegalArgumentException("Missing PNG " + path);
        return image;
    }

    private static int delta(int a, int b) {
        return Math.max(Math.abs((a & 255) - (b & 255)), Math.max(Math.abs((a >> 8 & 255) - (b >> 8 & 255)),
                Math.abs((a >> 16 & 255) - (b >> 16 & 255))));
    }

    private static void row(String frame, String area, int total, int legacy, int current, int changed) {
        System.out.printf(Locale.ROOT,"%s\t%s\t%d\t%d\t%d\t%d%n", frame,area,total,legacy,current,changed);
    }

    private static boolean panel(String frame, boolean visible, BufferedImage old, BufferedImage live, BufferedImage bg) {
        int total = 0, legacy = 0, current = 0, changed = 0;
        for (int y=0;y<138;y++) for (int x=0;x<142;x++) {
            // Omit all armour slots, both status icons, and all native text bounds.
            if (y>=8 && y<136 && ((x>=10 && x<42) || (x>=48 && x<134))) continue;
            int ink=bg.getRGB(x/2,y/2);
            if ((ink>>>24)!=255) continue;
            int a=old.getRGB(x,y), b=live.getRGB(x,y);
            total++;
            if (delta(a,ink)<=8) legacy++;
            if (delta(b,ink)<=8) current++;
            if (delta(a,b)>32) changed++;
        }
        row(frame,"panel-matching-background",total,legacy,current,changed);
        return visible ? Math.min(legacy,current) > total*.98 : Math.max(legacy,current) < total*.20;
    }

    private static boolean slot(String frame, String name, int x0, int y0, boolean present,
                                BufferedImage old, BufferedImage live, BufferedImage bg) {
        int legacy=0,current=0,changed=0;
        for (int y=y0*2;y<y0*2+32;y++) for (int x=x0*2;x<x0*2+32;x++) {
            int a=old.getRGB(x,y),b=live.getRGB(x,y),ink=bg.getRGB(x/2,y/2);
            if (delta(a,ink)>32) legacy++;
            if (delta(b,ink)>32) current++;
            if (delta(a,b)>32) changed++;
        }
        row(frame,name,1024,legacy,current,changed);
        return present ? Math.min(legacy,current)>48 : Math.max(legacy,current)<12;
    }

    private static boolean hand(String frame,String tool,int y0,BufferedImage old,BufferedImage live,Path assets) throws Exception {
        var sprite=read(assets.resolve("item/"+tool+".png"));
        int total=0,legacy=0,current=0,changed=0;
        for (int y=0;y<32;y++) for (int x=0;x<32;x++) {
            int texel=sprite.getRGB(x,y);
            if ((texel>>>24)!=255) continue;
            int a=old.getRGB(10+x,y0*2+y), b=live.getRGB(10+x,y0*2+y);
            total++;
            if (delta(a,texel)<=32) legacy++;
            if (delta(b,texel)<=32) current++;
            if (delta(a,b)>32) changed++;
        }
        row(frame,tool+"-matching-sprite",total,legacy,current,changed);
        return Math.min(legacy,current)>total*.7;
    }

    // Compare the centre of the player's back within each renderer, between diamond armour and its attachment.
    private static int back(BufferedImage bare, BufferedImage fitted) {
        if (bare.getWidth()!=fitted.getWidth() || bare.getHeight()!=fitted.getHeight())
            throw new IllegalArgumentException("Camera changed between diamond and attached frames");
        int h=bare.getHeight(), changed=0;
        for(int dy=0;dy<100;dy++) for(int dx=-20;dx<20;dx++) {
            int x=bare.getWidth()/2+dx*h/1000, y=(490+dy)*h/1000;
            if (delta(bare.getRGB(x,y),fitted.getRGB(x,y))>32) changed++;
        }
        return changed;
    }

    public static void main(String[] args) throws Exception {
        if (args.length!=2 && (args.length!=3 || !args[2].equals("--strict")))
            throw new IllegalArgumentException("legacy-screenshots current-screenshots [--strict]");
        var assets=Path.of("common/src/main/resources/assets/ic2/textures");
        var bg=read(assets.resolve("gui/guioverlay.png"));
        BufferedImage diamondOld=null,diamondNew=null;
        boolean ok=true;
        System.out.println("frame\tarea\tpixels\tlegacyInkOrMatches\tcurrentInkOrMatches\tchangedOver32");
        for(int i=0;i<FRAMES.length;i++) {
            String frame=FRAMES[i], file="equipment-"+frame+".png";
            var old=read(Path.of(args[0],file));
            var live=read(Path.of(args[1],file));
            boolean visible=i<4 || i>=8;
            ok &= panel(frame,visible,old,live,bg);
            if(i==4) {
                diamondOld=old;
                diamondNew=live;
            } else if(i==5) {
                int a=back(diamondOld,old),b=back(diamondNew,live);
                row(frame,"back-change-from-diamond",4000,a,b,-1);
                ok &= Math.min(a,b)>100;
            }
            if(!visible) continue;
            for(int part=0;part<4;part++)
                ok &= slot(frame,SLOTS[part],5,4+16*part,i<4 || part<2,old,live,bg);
            ok &= slot(frame,"jetpack-marker",50,20,i==11,old,live,bg);
            if(i==8 || i==9) {
                ok &= hand(frame,"drill",74,old,live,assets);
                ok &= hand(frame,"diamond_drill",124,old,live,assets);
            }
        }
        if (!ok && args.length==3) throw new AssertionError("Equipment layout, scale, or attachment mismatch");
    }
}
