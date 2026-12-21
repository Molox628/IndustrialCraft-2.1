package ic2.port.logic;

import java.util.LinkedHashMap;
import java.util.Map;

/** Experimental ScrapboxRecipeManager weights expressed in hundredths. */
public final class ScrapBox {
    static final Map<String, Integer> WEIGHTS = new LinkedHashMap<>();
    public static final int TOTAL;
    static {
        for (String row : Recipes.lines("scrapbox.tsv")) {
            var fields = row.split("\t");
            WEIGHTS.put(fields[0], Integer.parseInt(fields[1]));
        }
        TOTAL = WEIGHTS.values().stream().mapToInt(Integer::intValue).sum();
    }

    public static String draw(int roll) {
        if (roll < 0 || roll >= TOTAL) throw new IllegalArgumentException("Out of range");
        for (var entry : WEIGHTS.entrySet()) {
            roll -= entry.getValue();
            if (roll < 0) return entry.getKey();
        }
        throw new IllegalStateException("Empty scrap box");
    }
    private ScrapBox() {}
}
