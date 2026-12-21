import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Read the three unmodified scale-2 game captures. Each cell is 16 by 16 logical pixels. */
final class IconDiff {
    private static final int BACKGROUND = 0x8b8b8b;
    private static BufferedImage sheet(String folder,int page) throws Exception {
        var image = ImageIO.read(Path.of(folder,"icons-"+page+".png").toFile());
        if (image == null || image.getWidth()<920 || image.getHeight()<560 ||
                (image.getRGB(10,10)&0xffffff)!=BACKGROUND)
            throw new IllegalArgumentException("Missing icon panel in "+folder+" on page "+page);
        return image;
    }

    private static int difference(int a,int b) {
        int r=Math.abs((a>>16&255)-(b>>16&255));
        int g=Math.abs((a>>8&255)-(b>>8&255));
        int blue=Math.abs((a&255)-(b&255));
        return Math.max(r,Math.max(g,blue));
    }

    public static void main(String[] args) throws Exception {
        if (args.length!=3) throw new IllegalArgumentException("creative.tsv reference-screenshots current-screenshots");
        var items = Files.readAllLines(Path.of(args[0]));
        if (items.size()!=628) throw new IllegalArgumentException("Unexpected catalog size");
        System.out.println("index\titem\tvariant\toriginalInk\tactualInk\tshapeChanged\texact\tchangedOver32\tmagenta");
        for (int page=0;page<3;page++) {
            var old=sheet(args[1],page);
            var live=sheet(args[2],page);
            for (int cell=0;cell<240;cell++) {
                int idx=page*240+cell;
                if (idx>=items.size()) break;
                int x=2*(16+(cell%20)*22), y=2*(16+(cell/20)*22);
                int before=0, after=0, shape=0, exact=0, changed=0, pink=0;
                for (int j=0;j<32;j++) for (int i=0;i<32;i++) {
                    int a=old.getRGB(x+i,y+j)&0xffffff;
                    int b=live.getRGB(x+i,y+j)&0xffffff;
                    boolean aa=difference(a,BACKGROUND)>4, bb=difference(b,BACKGROUND)>4;
                    if (aa) before++;
                    if (bb) after++;
                    if (aa!=bb) shape++;
                    if (a==b) exact++;
                    if (difference(a,b)>32) changed++;
                    if (b==0xf800f8 || b==0xff00ff) pink++;
                }
                var fields=items.get(idx).split("\t",2);
                System.out.printf("%d\t%s\t%s\t%d\t%d\t%d\t%d\t%d\t%d%n",idx,fields[0],
                        fields.length>1 ? fields[1] : "",before,after,shape,exact,changed,pink);
            }
        }
    }
}
