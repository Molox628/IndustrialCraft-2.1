package ic2.port.catalog;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/** Ordered 2.8.222-ex112 client inventory. One entry describes one complete stack. */
public final class CreativeCatalog {
    public record Entry(String id, String kind, String value) {
        static Entry parse(String line) {
            int tab=line.indexOf('\t');
            if (tab<0) return new Entry(line,"","");
            int split=line.indexOf('=',tab);
            if (split<0) throw new IllegalArgumentException(line);
            return new Entry(line.substring(0,tab),line.substring(tab+1,split),line.substring(split+1));
        }
        public int amount() { return Integer.parseInt(value); }
    }

    public static final List<Entry> STACKS = read();

    private static List<Entry> read() {
        var stream=Objects.requireNonNull(CreativeCatalog.class.getResourceAsStream("/ic2/creative.tsv"));
        try (var lines=new BufferedReader(new InputStreamReader(stream,StandardCharsets.UTF_8))) {
            return lines.lines().map(Entry::parse).toList();
        } catch (IOException error) { throw new UncheckedIOException(error); }
    }

    /** The old mod checks Mdd > 1029 and Mdd < 1102 during startup. */
    public static boolean seasonal(LocalDate date) {
        int day=date.getMonthValue()*100+date.getDayOfMonth();
        return day>1029 && day<1102;
    }
    public static String icon(int frame) {
        int tick=Math.floorMod(frame,5000);
        return tick<2500 ? "ic2:mining_laser" : tick<3000 ? "minecraft:zombie_head"
                : tick<4500 ? "minecraft:skeleton_skull" : "ic2:nano_chestplate";
    }
    private CreativeCatalog() {}
}
