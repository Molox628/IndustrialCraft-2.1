import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Read an unmodified pair of GUI scale 2 captures. Only compare the toolbox slots. */
final class ToolboxDiff {
    static BufferedImage read(Path file) throws Exception {
        var image=ImageIO.read(file.toFile());
        if (image==null) throw new IllegalArgumentException("Missing image "+file);
        return image;
    }
    static int delta(int a,int b) {
        return Math.max(Math.abs((a&255)-(b&255)),Math.max(Math.abs((a>>8&255)-(b>>8&255)),
                Math.abs((a>>16&255)-(b>>16&255))));
    }
    static String identify(BufferedImage screen, int hotbar, BufferedImage closed, BufferedImage opened) {
        int x0=2*((screen.getWidth()/2-176)/2 + 8 + hotbar*18);
        int y0=2*((screen.getHeight()/2-166)/2 + 142);
        int likeOpen=0, likeClosed=0, reference=0;
        for(int y=0;y<32;y++) for(int x=0;x<32;x++) {
            int a=closed.getRGB(x/2,y/2), b=opened.getRGB(x/2,y/2);
            if ((a>>>24)!=255 || (b>>>24)!=255 || delta(a,b)<64) continue;
            int c=screen.getRGB(x+x0,y+y0);
            if (delta(c,a)<=31) likeClosed++;
            if (delta(c,b)<=31) likeOpen++;
            reference++;
        }
        if (reference<32) throw new AssertionError("Too few distinct toolbox samples "+reference);
        return likeClosed>reference*.95?"closed":likeOpen>reference*.95?"open":"unknown";
    }
    public static void main(String[] args) throws Exception {
        if (args.length!=2 && !(args.length==3 && args[2].equals("--strict")))
            throw new IllegalArgumentException("legacy-screenshots current-screenshots [--strict]");
        var folder=Path.of("common/src/main/resources/assets/ic2/textures/item");
        var closed=read(folder.resolve("tool_box.png"));
        var opened=read(folder.resolve("tool_box_open.png"));
        System.out.println("hand\thotbarIndex\tlegacy\tcurrent");
        boolean ok=true;
        for(String hand:new String[]{"main","off"}) {
            var file="hands-box-"+hand+"-open.png";
            var old=read(Path.of(args[0],file));
            var live=read(Path.of(args[1],file));
            for(int slot:new int[]{0,4}) {
                if(hand.equals("off") && slot==0) continue;
                String before=identify(old,slot,closed,opened), now=identify(live,slot,closed,opened);
                System.out.println(hand+"\t"+slot+"\t"+before+"\t"+now);
                // Some 1.12 off-hand menus also mark an equal spare toolbox as open.
                if (!hand.equals("off")) ok &= before.equals(slot==0?"open":"closed");
                ok &= !before.equals("unknown") && now.equals(slot==0?"open":"closed");
            }
        }
        if(args.length==3 && !ok) throw new AssertionError("Unexpected toolbox appearance");
    }
}
