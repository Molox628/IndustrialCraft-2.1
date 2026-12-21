import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import javax.imageio.ImageIO;

/** Compare the IC² information badge in existing 2x GUI captures. Works with both
 * a live survey directory and a flattened release report containing screens.tsv. */
final class UpgradeInfoDiff {
    private static final int SCALE=2, SIZE=10*SCALE, FULL=SIZE*SIZE;

    private static int matches(Path file,BufferedImage icon,int width,int height) throws IOException {
        BufferedImage image=ImageIO.read(file.toFile());
        int x0=((image.getWidth()/SCALE-width)/2+3)*SCALE;
        int y0=((image.getHeight()/SCALE-height)/2+3)*SCALE;
        int hits=0;
        for (int y=0;y<SIZE;y++) for (int x=0;x<SIZE;x++) {
            int expected=icon.getRGB(x/SCALE,y/SCALE), actual=image.getRGB(x0+x,y0+y);
            if (Math.abs((expected&255)-(actual&255))<10 &&
                    Math.abs((expected>>8&255)-(actual>>8&255))<10 &&
                    Math.abs((expected>>16&255)-(actual>>16&255))<10) hits++;
        }
        return hits;
    }

    public static void main(String[] args) throws Exception {
        if (args.length<2) throw new IllegalArgumentException("survey directory, original screenshot directories, [--strict]");
        boolean strict=args[args.length-1].equals("--strict");
        var originals=Arrays.stream(args,1,args.length-(strict?1:0)).map(Path::of).toList();
        var survey=Path.of(args[0]);
        var pictures=Files.isDirectory(survey.resolve("screenshots"))?survey.resolve("screenshots"):survey;
        var icon=ImageIO.read(Path.of("common/src/main/resources/assets/ic2/textures/gui/infobutton.png").toFile());
        int before=0,after=0;
        var pages=new HashSet<String>();
        var failures=new java.util.ArrayList<String>();
        System.out.println("machine\toriginalPixels\tcurrentPixels\tmismatch");
        for (String row:Files.readAllLines(survey.resolve("screens.tsv"))) {
            String[] r=row.split("\t",-1);
            if (r[0].equals("machine")) continue;
            if (!pages.add(r[0])) throw new IOException("Duplicate panel "+r[0]);
            int w=Integer.parseInt(r[2]),h=Integer.parseInt(r[3]);
            var name=r[0]+".png";
            Path file=originals.stream().map(dir->dir.resolve(name)).filter(Files::isRegularFile)
                    .findFirst().orElseThrow(()->new IOException("No original image for "+name));
            int old=matches(file,icon,w,h), current=matches(pictures.resolve(name),icon,w,h);
            // In the two 1.12.2 RCI screenshots the long title covers some badge pixels.
            boolean expected=old>FULL*3/4;
            if (expected) before++;
            if (current==FULL) after++;
            boolean mismatch=expected ? current!=FULL : current>FULL*3/4;
            if (mismatch) failures.add(r[0]);
            System.out.println(r[0]+"\t"+old+"\t"+current+"\t"+mismatch);
        }
        System.err.println(pages.size()+" panels, "+before+" original badges, "+after+" current badges, differences "+failures);
        if (strict && (pages.size()!=104 || before!=42 || after!=before || !failures.isEmpty()))
            throw new AssertionError("Expected all 42 original badges in a full 104-panel survey");
    }
}
