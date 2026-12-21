import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Compare two unmodified 2x GUI captures made by ClientProbe and IconSurvey. */
final class ObscuratorDiff {
    private static final String[] SIDES = {"down", "up", "north", "south", "west", "east", "control"};

    private static BufferedImage load(String folder) throws Exception {
        var image = ImageIO.read(Path.of(folder, "obscurator.png").toFile());
        if (image == null || image.getWidth() < 328 || image.getHeight() < 108
                || (image.getRGB(10, 10) & 0xffffff) != 0x8b8b8b)
            throw new IllegalArgumentException("Missing 2x obscurator panel in " + folder);
        return image;
    }

    private static int delta(int a, int b) {
        return Math.max(Math.abs((a & 255) - (b & 255)), Math.max(Math.abs((a >> 8 & 255) - (b >> 8 & 255)),
                Math.abs((a >> 16 & 255) - (b >> 16 & 255))));
    }

    private static boolean window(int x, int y) {
        // Exact alpha > 128 mask in textures/items/tool/electric/obscurator_mask.png.
        return x >= 4 && x < 20 && y >= 4 && y < 20 && (x > 4 && x < 19 || y > 4 && y < 19);
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2 && (args.length != 3 || !args[2].equals("--strict")))
            throw new IllegalArgumentException("reference-screenshots current-screenshots [--strict]");
        var old = load(args[0]);
        var live = load(args[1]);
        boolean ok = true;
        System.out.println("tint\tside\toldInk\tnewInk\toutsideMask\texact\tchangedOver32\tmaxDelta");
        for (int row = 0; row < 2; row++) for (int side = 0; side < SIDES.length; side++) {
            int left = 32 + side * 44, top = 32 + row * 44, control = 32 + 6 * 44;
            int inkOld = 0, inkNew = 0, outside = 0, exact = 0, changed = 0, max = 0;
            for (int y = 0; y < 32; y++) for (int x = 0; x < 32; x++) {
                int a = old.getRGB(left + x, top + y), b = live.getRGB(left + x, top + y);
                boolean touchedOld = delta(a, old.getRGB(control + x, top + y)) > 1;
                boolean touchedNew = delta(b, live.getRGB(control + x, top + y)) > 1;
                if (touchedOld) inkOld++;
                if (touchedNew) inkNew++;
                if (!window(x, y) && (touchedOld || touchedNew)) outside++;
                int difference = delta(a, b);
                if (difference == 0) exact++;
                if (difference > 32) changed++;
                max = Math.max(max, difference);
            }
            System.out.printf("%s\t%s\t%d\t%d\t%d\t%d\t%d\t%d%n", row == 0 ? "none" : "4fd897",
                    SIDES[side], inkOld, inkNew, outside, exact, changed, max);
            ok &= outside == 0 && changed == 0 && (side == 6 || inkOld > 200 && inkNew > 200);
        }
        if (args.length == 3 && !ok) throw new AssertionError("Obscurator preview mismatch");
    }
}
