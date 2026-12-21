package ic2.api.recipe;

import java.util.List;
import java.util.ServiceLoader;

/**
 * Machine recipes use fully qualified registry IDs. Register after IC2 during common initialization,
 * in the same order on client and server. The machine key is its path (e.g. macerator).
 * The optional secondary input is null for a single ingredient. No existing key is overwritten.
 */
public interface MachineRecipes {
    record Stack(String id, int count) {}
    record Recipe(String machine, int mode, Stack input, Stack secondary, List<Stack> outputs, int requirement) {
        public Recipe { outputs = List.copyOf(outputs); }
    }
    List<Recipe> all();
    void register(Recipe recipe);
    static MachineRecipes get() {
        return ServiceLoader.load(MachineRecipes.class, MachineRecipes.class.getClassLoader())
                .findFirst().orElseThrow(() -> new IllegalStateException("IC2 Experimental is not installed"));
    }
}
