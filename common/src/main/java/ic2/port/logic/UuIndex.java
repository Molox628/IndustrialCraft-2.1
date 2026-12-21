package ic2.port.logic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;

/** IC2's UU graph. One unit is the world-scan value of cobblestone (0.01 mB). */
public final class UuIndex {
    public record Ingredient(List<String> alternatives, int count) {
        public Ingredient {
            alternatives = List.copyOf(alternatives);
            if (count <= 0 || alternatives.isEmpty()) throw new IllegalArgumentException("Missing UU ingredient");
        }
        public Ingredient(Recipes.Stack stack) { this(List.of(stack.id()), stack.count()); }
    }

    private record Rule(List<Ingredient> inputs, Recipes.Stack output, double cost) {}
    private final Map<String, Double> values = new HashMap<>();
    private final List<Rule> rules = new ArrayList<>();

    public UuIndex() { this(false); }

    public UuIndex(boolean integrated) { this(integrated,(item,tag) -> false); }

    public UuIndex(boolean integrated, BiPredicate<String,String> hasTag) {
        new ExperimentalUu(hasTag).populate(values);
        // The transmitter has a finite price on a dedicated Forge server. The integrated
        // registry exposes an unpriced pattern for the same item (tools/legacy/scanner.tsv).
        if (integrated) values.remove("ic2:frequency_transmitter");
        for (Recipes.Recipe recipe : Recipes.all()) {
            var inputs = new ArrayList<Ingredient>();
            inputs.add(new Ingredient(recipe.input()));
            if (recipe.secondary() != null) inputs.add(new Ingredient(recipe.secondary()));
            for (var output : recipe.outputs()) {
                if (!ExperimentalUu.mapped(output.id()))
                    add(inputs,output,recipe.machine().equals("canner") ? 0 : 14);
            }
        }
    }

    /** A 26.4 recipe for a renamed vanilla block must not lower the 1.12.2 pattern price. */
    public boolean hasLegacyEntry(String id) { return ExperimentalUu.mapped(id); }

    public String find(String sample) {
        String pattern=ExperimentalUu.pattern(sample);
        return Double.isFinite(get(pattern)) ? pattern : "";
    }

    public void add(List<Ingredient> inputs, Recipes.Stack output, double cost) {
        if (!inputs.isEmpty() && cost >= 0) rules.add(new Rule(List.copyOf(inputs), output, cost));
    }

    public void resolve() {
        // Each recipe can lower its outputs multiple times as cheaper input variants become available.
        boolean changed;
        do {
            changed = false;
            for (var rule : rules) {
                double sum = rule.cost;
                for (var input : rule.inputs) {
                    double best = Double.POSITIVE_INFINITY;
                    for (String id : input.alternatives) best = Math.min(best, get(id));
                    sum += best * input.count;
                    if (!Double.isFinite(sum)) break;
                }
                double value = sum / rule.output.count();
                if (value < get(rule.output.id()) - 1e-9) {
                    values.put(rule.output.id(), value);
                    changed = true;
                }
            }
        } while (changed);
        rules.clear();
    }

    public double get(String id) { return values.getOrDefault(id, Double.POSITIVE_INFINITY); }
    public double milliBuckets(String id) { return get(id) * 0.01; }
}
