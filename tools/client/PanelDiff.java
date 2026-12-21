import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;

/** Measure the centered GUI only. Neither screenshots nor palettes are modified.
 * Input captures must have GUI scale 2. This report includes fonts, animations and item icons. */
final class PanelDiff {
    private record Size(int width,int height) {}
    private static final int SCALE=2;
    private static Map<String,Size> load(Path table) throws IOException {
        Map<String,Size> result=new HashMap<>();
        for (String line:Files.readAllLines(table)) {
            String[] r=line.split("\t",-1);
            if (r[0].equals("machine") || r[2].isEmpty() || r[3].isEmpty()) continue;
            result.put(r[0],new Size(Integer.parseInt(r[2]),Integer.parseInt(r[3])));
        }
        return result;
    }
    private static int[] samples(BufferedImage image,Size size) {
        int width=SCALE*size.width,height=SCALE*size.height;
        int left=((image.getWidth()/SCALE-size.width)/2)*SCALE;
        int top=((image.getHeight()/SCALE-size.height)/2)*SCALE;
        return image.getRGB(left,top,width,height,null,0,width);
    }
    private static int deviation(int a,int b) {
        int r=Math.abs((a>>16&255)-(b>>16&255));
        int g=Math.abs((a>>8&255)-(b>>8&255));
        int blue=Math.abs((a&255)-(b&255));
        return Math.max(r,Math.max(g,blue));
    }
    public static void main(String[] args) throws Exception {
        if (args.length<3) throw new IllegalArgumentException("Path to original screens.tsv, survey profile, one or more original screenshots folders");
        var reference=load(Path.of(args[0]));
        Path live=Path.of(args[1]);
        System.out.println("machine\twidth\theight\tsamples\texact\twithin4\tchangedOver32\tmostChangedBandY");
        for (var entry:load(live.resolve("screens.tsv")).entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
            String name=entry.getKey();
            var size=entry.getValue();
            Path actual=live.resolve("screenshots").resolve(name+".png");
            if (!size.equals(reference.get(name)) || !Files.isRegularFile(actual)) continue;
            for (int i=2;i<args.length;i++) {
                Path old=Path.of(args[i]).resolve(name+".png");
                if (!Files.isRegularFile(old)) continue;
                int[] a=samples(ImageIO.read(old.toFile()),size);
                int[] b=samples(ImageIO.read(actual.toFile()),size);
                int exact=0,small=0,large=0,maxBand=0;
                int[] bands=new int[(size.height+7)/8];
                for (int j=0;j<a.length;j++) {
                    int d=deviation(a[j],b[j]);
                    if (d==0) exact++;
                    if (d<=4) small++;
                    if (d>32) {
                        large++;
                        int band=j/(SCALE*size.width)/(SCALE*8);
                        if (++bands[band]>bands[maxBand]) maxBand=band;
                    }
                }
                System.out.printf("%s\t%d\t%d\t%d\t%d\t%d\t%d\t%d%n",name,size.width,size.height,a.length,exact,small,large,maxBand*8);
                break;
            }
        }
    }
}
