package ic2.port;

import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Optional observations from a local 1.12.2 run. A present but invalid file must still fail. */
public final class PrivateReference {
    private static final Path ROOT = Files.isDirectory(Path.of("common/src")) ? Path.of(".") : Path.of("..");
    private static final Path CAPTURES = ROOT.resolve(".work/reference");
    public static final Path MACHINE_RECIPES = CAPTURES.resolve("reference/machine-recipes.tsv");

    private PrivateReference() {}

    public static Path legacy(String filename) {
        Path table = CAPTURES.resolve("tools/legacy").resolve(filename);
        assumeTrue(Files.isRegularFile(table), () -> "Optional local capture unavailable: " + table);
        return table;
    }
}
