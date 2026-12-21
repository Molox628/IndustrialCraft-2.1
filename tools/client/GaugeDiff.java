import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import javax.imageio.ImageIO;

/** Inspect only the original IC2 sprite rectangles. All coordinates are in GUI pixels at scale two. */
final class GaugeDiff {
    private record Area(String name,int x,int y,int width,int height) {
        int[] pixels(BufferedImage raster,int uiHeight) {
            int left = (raster.getWidth()/2-(uiHeight==243 ? 212 : 176))/2*2, top = (raster.getHeight()/2-uiHeight)/2*2;
            return raster.getRGB(left+2*x,top+2*y,2*width,2*height,null,0,2*width);
        }
    }
    private static Area bolt(int x,int y) { return new Area("bolt",x,y,7,13); }
    private static Area bar(int x,int y) { return new Area("bar",x,y,24,9); }
    private static Area progress(int x,int y,int w,int h) { return new Area("progress",x,y,w,h); }
    private static final Map<String,Area[]> rectangles = new TreeMap<>(Map.ofEntries(
            Map.entry("nuclear_reactor",new Area[]{new Area("heat",7,136,100,13),
                    new Area("inlet",10,54,12,47),new Area("outlet",190,54,12,47),
                    new Area("row0",26,23,160,2),new Area("row1",26,41,160,2),new Area("row2",26,59,160,2),
                    new Area("row3",26,77,160,2),new Area("row4",26,95,160,2),new Area("row5",26,113,160,2),
                    new Area("row6",26,131,160,2)}),
            Map.entry("canner",new Area[]{new Area("inlet",43,46,12,47),new Area("outlet",121,46,12,47)}),
            Map.entry("fermenter",new Area[]{new Area("inlet",38,49,48,30),new Area("outlet",129,26,12,47)}),
            Map.entry("generator",new Area[]{bar(100,39),new Area("fuel",57,36,13,13)}),
            Map.entry("batbox",new Area[]{bar(79,38)}),
            Map.entry("macerator",new Area[]{bolt(59,37),progress(80,38,21,11)}),
            Map.entry("electric_furnace",new Area[]{bolt(59,37),progress(80,35,22,15)}),
            Map.entry("compressor",new Area[]{bolt(59,37),progress(80,35,22,15)}),
            Map.entry("extractor",new Area[]{bolt(59,37),progress(80,35,22,15)}),
            Map.entry("recycler",new Area[]{bolt(59,37),progress(80,35,18,15)}),
            Map.entry("metal_former",new Area[]{bolt(20,37),progress(52,39,46,9)}),
            Map.entry("block_cutter",new Area[]{bolt(29,37),progress(55,33,46,17)}),
            Map.entry("ore_washing_plant",new Area[]{bolt(15,38),progress(103,39,18,18)}),
            Map.entry("centrifuge",new Area[]{bolt(15,38),progress(84,25,3,28),new Area("heat",68,67,20,4)})));
    private static int delta(int a,int b) {
        return Math.max(Math.abs((a & 255)-(b & 255)),
            Math.max(Math.abs((a>>8 & 255)-(b>>8 & 255)),Math.abs((a>>16 & 255)-(b>>16 & 255))));
    }
    /** The original coolant is blue and its heated counterpart red. All frames have
     * a channel difference above 20 inside the liquid. The frame and scale are grey. */
    private static boolean liquid(int rgb, boolean inlet) {
        int blueMinusRed=(rgb & 255)-((rgb>>>16) & 255);
        return (inlet ? blueMinusRed : -blueMinusRed)>20;
    }

    public static void main(String[] args) throws Exception {
        if (args.length<2) throw new IllegalArgumentException("Original screenshots, new screenshots, optional --strict");
        boolean strict = args.length>2 && args[2].equals("--strict");
        int mismatches=0, rows=0, bad=0;
        System.out.println("machine\tgauge\tpercent\tsamples\texact\twithin4\tchangedOver32\toriginalFill\tactualFill\tboundaryMismatch");
        for (var entry : rectangles.entrySet()) {
            String machine = entry.getKey();
            int height = switch (machine) {
                case "batbox" -> 196;
                case "nuclear_reactor" -> 243;
                case "canner","fermenter" -> 184;
                default -> 166;
            };
            BufferedImage initial=null, baseline=null;
            for (int percent : new int[]{0,1,10,25,33,50,67,75,90,99,100}) {
                String file=machine+"-gauge-"+percent+".png";
                var original=ImageIO.read(Path.of(args[0],file).toFile());
                var current=ImageIO.read(Path.of(args[1],file).toFile());
                if (percent==0) { initial=original; baseline=current; }
                for (Area area:entry.getValue()) {
                    int[] a=area.pixels(original,height), b=area.pixels(current,height);
                    int[] unfilled=area.pixels(initial,height), clean=area.pixels(baseline,height);
                    boolean inlet=area.name.equals("inlet");
                    boolean tank=inlet || area.name.equals("outlet");
                    int exact=0,small=0,large=0,expected=0,actual=0,boundary=0;
                    for (int i=0;i<a.length;i++) {
                        int diff=delta(a[i],b[i]);
                        if (diff==0) exact++;
                        if (diff<=4) small++;
                        if (diff>32) large++;
                        if (tank && liquid(a[i],inlet)!=liquid(b[i],inlet)) boundary++;
                        if (delta(a[i],unfilled[i])>4) expected++;
                        if (delta(b[i],clean[i])>4) actual++;
                    }
                    System.out.printf("%s\t%s\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%d%n",machine,area.name,percent,
                            a.length,exact,small,large,expected,actual,boundary);
                    rows++;
                    // Only the phase of the two animated textures may differ.
                    if (tank ? boundary!=0 : exact!=a.length) mismatches++;
                    if (area.name.startsWith("row")) {
                        if (expected!=actual) bad++;
                    } else if (percent==100 && (expected==0 || actual==0)) {
                        System.err.println("No fill for "+file+" "+area.name);
                        bad++;
                    }
                }
            }
        }
        if (rows!=396 || bad>0 || strict && mismatches>0)
            throw new AssertionError(rows+" readings, missing fills "+bad+", nonidentical readings "+mismatches);
    }
}
