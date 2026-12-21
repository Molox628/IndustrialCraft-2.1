package ic2.port.assets;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

/** Run exactly the dedicated-server importer for optional local comparisons. */
public final class ImportFixtures {
    public static void main(String[] args) throws Exception {
        Path original = Path.of(args[0]);
        if (Files.size(original) != LegacyAssets.LENGTH) throw new IllegalArgumentException("Wrong IC2 release");
        Path dest = Path.of(args[1]).toAbsolutePath().normalize();
        Path work = Files.createTempDirectory("ic2-data-test-");
        try {
            var importer = LegacyAssets.server(work);
            var result = importer.prepare(() -> Files.readAllBytes(original));
            if (result != LegacyAssets.Result.READY) throw new IllegalStateException("IC2 import: " + result);
            var data = importer.snapshot();
            for (String name : data.paths()) {
                Path path = dest.resolve(name).normalize();
                if (!path.startsWith(dest)) throw new IllegalArgumentException(name);
                Files.createDirectories(path.getParent());
                try (var stream = data.open(name)) {
                    Files.copy(stream, path, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
            System.out.println("PASS verified local recipe and menu fixtures: " + data.paths().size());
        } finally {
            try (var paths = Files.walk(work)) {
                for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
    }
}
