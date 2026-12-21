package ic2.port.logic;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Built-in recipes come from the verified local import. Add-ons can register during loader startup. */
public final class Recipes {
    public record Stack(String id, int count) {
        public Stack {
            if (!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || id.equals("minecraft:air") || count <= 0)
                throw new IllegalArgumentException("Invalid recipe stack " + id + "*" + count);
        }

        static Stack parse(String value) {
            int index = value.indexOf('*');
            return new Stack(value.substring(0, index), Integer.parseInt(value.substring(index + 1)));
        }

        boolean matches(Machine.Slots slots, int slot) {
            return count <= slots.count(slot) && id.equals(slots.item(slot));
        }
    }

    /** Requirement is the minimum heat, minimum blade hardness or fluid consumption in mB. */
    public record Recipe(String machine, int mode, Stack input, Stack secondary, List<Stack> outputs, int requirement) {
        public Recipe {
            Objects.requireNonNull(input);
            outputs = List.copyOf(outputs);
            if (!Machine.ids().contains(machine) || mode < 0 || mode > (machine.equals("metal_former") ? 2 : 0)
                    || outputs.isEmpty() || outputs.size() > 3 || requirement < 0)
                throw new IllegalArgumentException("Invalid recipe for " + machine + " from " + input);
        }
    }

    private record Key(String machine, int mode, String input) {}
    private static final class Index {
        final Map<Key, List<Recipe>> byInput = new ConcurrentHashMap<>();
        final Set<String> containers = ConcurrentHashMap.newKeySet();

        void add(Recipe recipe) {
            var key = new Key(recipe.machine, recipe.mode, recipe.input.id);
            byInput.compute(key, (ignored, values) -> {
                if (values == null) return List.of(recipe);
                for (Recipe old : values) {
                    if (recipe.secondary == null || old.secondary == null || old.secondary.id.equals(recipe.secondary.id))
                        throw new IllegalArgumentException("Duplicate IC2 recipe " + key);
                }
                var revised = new java.util.ArrayList<>(values);
                revised.add(recipe);
                return List.copyOf(revised);
            });
            if (recipe.machine.equals("canner") && recipe.secondary != null) containers.add(recipe.secondary.id);
        }
    }

    private static final Index early = new Index();
    private static volatile Index installed;

    private static Index index() {
        var current = installed;
        if (current != null) return current;
        return load();
    }

    // A lookup before title-screen setup must not permanently initialize an empty table.
    private static synchronized Index load() {
        if (installed != null) return installed;
        if (!ic2.port.assets.GameData.ready() && Recipes.class.getResource("/ic2/machine-recipes.tsv") == null)
            return early;
        var next = new Index();
        var table = lines("machine-recipes.tsv");
        for (String line : table.subList(1, table.size())) {
            String[] columns = line.split("\t");
            next.add(new Recipe(columns[1], Integer.parseInt(columns[2]), Stack.parse(columns[3]),
                    columns[4].isEmpty() ? null : Stack.parse(columns[4]),
                    Arrays.stream(columns[5].split("[+]")).map(Stack::parse).toList(), Integer.parseInt(columns[6])));
        }
        // Enrichment uses its own fluid transfer rules. Only solid recipes enter this index.
        for (var group : early.byInput.values()) for (Recipe addition : group) {
            try {
                next.add(addition);
            } catch (IllegalArgumentException conflict) {
                System.getLogger("ic2.recipes").log(System.Logger.Level.WARNING,
                        "Rejected early add-on registration: " + conflict.getMessage());
            }
        }
        installed = next;
        return next;
    }

    static List<String> lines(String name) {
        var source = Objects.requireNonNull(ic2.port.assets.GameData.table(name), name);
        try (var reader = new BufferedReader(new InputStreamReader(source, StandardCharsets.UTF_8))) {
            return reader.lines().toList();
        } catch (IOException ex) {
            throw new UncheckedIOException(name, ex);
        }
    }

    public static synchronized void register(Recipe recipe) {
        index().add(recipe);
    }

    public static List<Recipe> all() {
        return index().byInput.values().stream().flatMap(List::stream).filter(RecipePolicy.current()::machine)
                .sorted(java.util.Comparator.comparing(Recipe::machine)
                .thenComparingInt(Recipe::mode).thenComparing(recipe -> recipe.input.id)).toList();
    }

    public static Recipe find(String machine, int mode, String input) {
        if (machine.equals("iron_furnace")) machine = "electric_furnace";
        var recipes = index().byInput.get(new Key(machine, mode, input));
        if (recipes == null) return null;
        for (Recipe recipe : recipes) if (RecipePolicy.current().machine(recipe)) return recipe;
        return null;
    }

    static boolean isContainer(String item) { return index().containers.contains(item); }

    public static Recipe find(String machine, int mode, String input, String secondary) {
        if (machine.equals("iron_furnace")) machine = "electric_furnace";
        var recipes = index().byInput.get(new Key(machine, mode, input));
        if (recipes != null) for (Recipe recipe : recipes) {
            if ((recipe.secondary == null || recipe.secondary.id.equals(secondary))
                    && RecipePolicy.current().machine(recipe)) return recipe;
        }
        return null;
    }

    private Recipes() {}
}
