package ic2.port.assets;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** One complete, verified snapshot per process. An open world never observes a partial update. */
public final class GameData {
    static final String RECIPE = "data/ic2/recipe/";
    static final int FILES = 457;
    private static volatile GameData active;
    private final Map<String, byte[]> files;

    GameData(Map<String, byte[]> verified) {
        if (verified.size() != FILES) throw new IllegalArgumentException("Incomplete IC2 game data");
        files = Map.copyOf(verified);
    }

    public static void activate(LegacyAssets assets) {
        active = Objects.requireNonNull(assets.snapshot(), "IC2 data has not passed validation");
    }

    public static boolean ready() { return active != null; }
    public static GameData current() { return Objects.requireNonNull(active, "Import IC2 before opening a world"); }

    public static InputStream table(String name) {
        var current = active;
        String path = "ic2/" + name;
        // The test source set contains generated fixtures only when running the local reference suite.
        if (current == null) return GameData.class.getResourceAsStream("/" + path);
        return current.open(path);
    }

    public Set<String> paths() { return files.keySet(); }

    public InputStream open(String path) {
        byte[] bytes = files.get(path);
        return bytes == null ? null : new ByteArrayInputStream(bytes);
    }

    static boolean source(String name) {
        return (name.startsWith("assets/ic2/config/") && name.endsWith(".ini"))
                || (name.startsWith("assets/ic2/guidef/") && name.endsWith(".xml"))
                || name.equals("ic2/core/block/machine/tileentity/TileEntityCanner.class")
                || name.equals("ic2/core/recipe/ScrapboxRecipeManager.class");
    }

    static void convert(Map<String, byte[]> source, Map<String, byte[]> output) throws IOException {
        output.putAll(LayoutImport.convert(source));
        output.putAll(MachineImport.convert(source));
        output.putAll(UuImport.convert(source, output));
        output.putAll(CraftingImport.convert(source));
    }
}
