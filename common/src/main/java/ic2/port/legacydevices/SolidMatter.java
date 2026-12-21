package ic2.port.legacydevices;

import ic2.api.energy.EnergyNode;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Experimental TileEntityMassFabricator and TileEntityAssemblyBench use solid UU. */
final class SolidMatter {
    static final String MATTER = "ic2:matter";
    static final int BENCH_CAPACITY = 20000;
    static final int DURATION = 40;
    static final int PER_TICK = 2;
    static final int MAX_SCRAP = 99999 + 450000;
    record Product(String id, int count) {}
    static final Map<Integer, Product> RECIPES = readRecipes();

    static Product product(int pattern) {
        Product result = RECIPES.get(pattern);
        return result != null && ic2.port.logic.RecipePolicy.current().industrial(result.id()) ? result : null;
    }

    static int amplifier(String id) {
        return switch (id) {
            case "ic2:scrap" -> 50000;
            case "ic2:scrap_box" -> 450000;
            default -> 0;
        };
    }

    record Step(int scrap, int consumed, boolean takeInput, boolean produced, boolean active) {}

    static Step advance(int eu, int capacity, int required, int scrap, int consumed, int tier,
                        boolean paused, String input, boolean outputFits) {
        if (paused || eu <= 0) return new Step(scrap, consumed, false, false, false);
        // A fully paid cycle can survive a full slot, pause or complete server restart.
        // Do not start consuming the next amplifier until this cycle has been delivered.
        if (eu >= capacity && consumed >= required)
            return new Step(scrap, outputFits ? 0 : consumed, false, outputFits, outputFits);
        int addition = scrap < 100000 ? amplifier(input) : 0;
        scrap += addition;
        int convert = Math.min(EnergyNode.packetSize(tier), Math.min(scrap, Math.max(0, eu - consumed)));
        scrap -= convert;
        consumed += convert;
        boolean ready = convert > 0 && eu >= capacity && consumed >= required;
        boolean produced = ready && outputFits;
        return new Step(scrap, produced ? 0 : consumed, addition != 0, produced, ready ? produced : convert > 0);
    }

    static int pattern(String shape) {
        if (!shape.matches("[.U]{9}")) throw new IllegalArgumentException(shape);
        int mask = 0;
        for (int i = 0; i < 9; i++) if (shape.charAt(i) == 'U') mask |= 1 << i;
        return mask;
    }

    private static Map<Integer, Product> readRecipes() {
        var in = ic2.port.assets.GameData.table("legacy-assembly.tsv");
        if (in == null) throw new IllegalStateException("Missing solid UU patterns");
        var recipes = new HashMap<Integer, Product>();
        try (var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; ) {
                String[] fields = line.split("\t");
                int shape = pattern(fields[0]);
                Product product = new Product(fields[1], Integer.parseInt(fields[2]));
                if (shape == 0 || product.count() < 1 || product.count() > 64 || recipes.put(shape, product) != null)
                    throw new IllegalStateException("Invalid solid UU pattern " + line);
            }
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
        return Map.copyOf(recipes);
    }

    private SolidMatter() {}
}
