package ic2.port.assets;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Imports a pinned release as data only. Never add the legacy JAR to a classpath or mods/. */
public final class LegacyAssets {
    public static final String FILENAME = "industrialcraft-2-2.8.222-ex112.jar";
    public static final int LENGTH = 8_698_102;
    private static final String SHA256 = "f96b1886b6d060b308fb811029d5c5cc76deb17b835aa368dcb6071f2de290d4";
    private static final byte[] META = """
            {"pack":{"description":"IndustrialCraft 2 Classic Resources","min_format":104,"max_format":104}}
            """.getBytes(StandardCharsets.UTF_8);

    public enum Result { READY, MISSING, WRONG_FILE, UNAVAILABLE, DISK_ERROR }
    @FunctionalInterface public interface Download { byte[] fetch() throws IOException; }
    private record Asset(String source, int size, String hash) {}
    private static final java.util.regex.Pattern ALLOWED = java.util.regex.Pattern.compile(
            "assets/ic2/(textures/.+\\.png(\\.mcmeta)?|sounds/.+\\.ogg)");
    private final Map<String, Asset> entries = new java.util.LinkedHashMap<>();
    private final Map<String, Integer> sources = new HashMap<>();
    private final LegacyTranslations languages;
    private final boolean server;
    private volatile GameData verifiedData;

    public GameData snapshot() { return verifiedData; }
    public static LegacyAssets server(Path gameDir) throws IOException { return new LegacyAssets(gameDir, true); }
    private final Path root;
    public final Path folder;
    public final Path pack;

    public LegacyAssets(Path gameDir) throws IOException { this(gameDir, false); }

    private LegacyAssets(Path gameDir, boolean server) throws IOException {
        this.server = server;
        root = gameDir.resolve("ic2");
        folder = root.resolve("import");
        pack = root.resolve(server ? "server-2.8.222.zip" : "classic-2.8.222.zip");
        if (server) {
            languages = null;
        } else {
            languages = addClientResources();
        }
        int count = entries.size();
        for (String line : new String(resource("import-data.tsv"), StandardCharsets.UTF_8).lines().toList()) {
            String[] parts = line.split("\t");
            String name = parts[0];
            if (parts.length != 3 || name.contains("..") || !name.matches(
                    "data/ic2/recipe/[a-z0-9_./-]+\\.json|ic2/[a-z0-9-]+\\.tsv"))
                throw new IOException("Unexpected IC2 data path");
            var asset = new Asset(name, Integer.parseInt(parts[1]), parts[2]);
            if (asset.size < 1 || asset.size > 512 * 1024 || entries.putIfAbsent(name, asset) != null)
                throw new IOException("Invalid IC2 data index");
        }
        if (entries.size() - count != GameData.FILES) throw new IOException("Incomplete IC2 data index");
    }

    private LegacyTranslations addClientResources() throws IOException {
        for (String line : new String(resource("legacy-assets.tsv"), StandardCharsets.UTF_8).lines().toList()) {
            String[] fields = line.split("\t");
            if (fields.length != 4 || !ALLOWED.matcher(fields[0]).matches()
                    || fields[0].contains("..") || fields[0].contains("\\")) throw new IOException("Invalid IC2 index");
            Asset asset = new Asset(fields[1], Integer.parseInt(fields[2]), fields[3]);
            entries.put(fields[0], asset);
            sources.put(asset.source, asset.size);
        }
        if (entries.size() != 1589) throw new IOException("Incomplete IC2 index");
        addMetadata("pack.mcmeta", META);
        addMetadata("assets/ic2/sounds.json", resource("legacy-sounds.json"));
        var languages = new LegacyTranslations(resource("legacy-lang.tsv"));
        sources.putAll(languages.inputs());
        for (var output : languages.outputs())
            entries.put(output.path(), new Asset(output.path(), output.size(), output.hash()));
        return languages;
    }

    public Map<String, byte[]> placeholderLanguages() throws IOException {
        return server ? Map.of() : languages.placeholders();
    }

    private void addMetadata(String name, byte[] data) {
        entries.put(name, new Asset(name, data.length, hash(data)));
    }

    private static byte[] resource(String name) throws IOException {
        try (InputStream stream = LegacyAssets.class.getResourceAsStream("/ic2/" + name)) {
            if (stream == null) throw new IOException("Missing IC2 manifest " + name);
            return stream.readAllBytes();
        }
    }

    private static String hash(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    public java.util.stream.Stream<String> spritePaths() {
        return entries.keySet().stream().filter(name -> name.endsWith(".png"))
                .map(name -> name.substring("assets/ic2/".length()));
    }

    public void createFolder() throws IOException {
        if (Files.isSymbolicLink(root) || Files.isSymbolicLink(folder)) throw new IOException("Unexpected link");
        Files.createDirectories(folder);
    }

    /** Validate every entry before handing a required ZIP to Minecraft, including both language overlays. */
    public boolean validPack() {
        try {
            return !Files.isSymbolicLink(root) && validate(pack);
        } catch (IOException | RuntimeException unreadable) {
            return false;
        }
    }

    private boolean validate(Path file) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > LENGTH) return false;
        var gameplay = new HashMap<String, byte[]>();
        try (var zip = new ZipFile(file.toFile())) {
            if (zip.size() != entries.size()) return false;
            for (var row : entries.entrySet()) {
                var entry = zip.getEntry(row.getKey());
                Asset spec = row.getValue();
                if (entry == null || entry.getSize() != spec.size) return false;
                try (var in = zip.getInputStream(entry)) {
                    byte[] bytes = in.readNBytes(spec.size + 1);
                    if (!hash(bytes).equals(spec.hash)) return false;
                    if (entry.getName().startsWith("ic2/") || entry.getName().startsWith(GameData.RECIPE))
                        gameplay.put(entry.getName(), bytes);
                }
            }
            verifiedData = new GameData(gameplay);
            return true;
        }
    }

    public Result prepare(Download download) {
        try {
            if (validPack()) return Result.READY;
            createFolder();
            boolean invalid = false;
            try (var jars = Files.newDirectoryStream(folder, path ->
                    path.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".jar"))) {
                for (Path path : jars) {
                    if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) continue;
                    invalid = true;
                    if (Files.size(path) != LENGTH) continue;
                    try (InputStream in = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
                        byte[] bytes = in.readNBytes(LENGTH + 1);
                        if (matches(bytes)) return install(bytes);
                    }
                }
            }
            if (download == null) return invalid ? Result.WRONG_FILE : Result.MISSING;
            byte[] bytes;
            try {
                bytes = download.fetch();
            } catch (IOException | RuntimeException unavailable) {
                return invalid ? Result.WRONG_FILE : Result.UNAVAILABLE;
            }
            if (!matches(bytes)) return Result.WRONG_FILE;
            return install(bytes);
        } catch (IOException | RuntimeException error) {
            return Result.DISK_ERROR;
        }
    }

    private static boolean matches(byte[] bytes) {
        return bytes != null && bytes.length == LENGTH && hash(bytes).equals(SHA256);
    }

    private Result install(byte[] verified) throws IOException {
        Map<String, byte[]> data = new HashMap<>();
        Map<String, byte[]> input = new HashMap<>();
        try (var jar = new ZipInputStream(new ByteArrayInputStream(verified))) {
            for (ZipEntry entry; (entry = jar.getNextEntry()) != null;) {
                if (GameData.source(entry.getName())) {
                    var bytes = jar.readNBytes(1024 * 1024 + 1);
                    if (bytes.length > 1024 * 1024) throw new IOException("Oversized IC2 data source");
                    input.put(entry.getName(), bytes);
                    continue;
                }
                Integer limit = sources.get(entry.getName());
                if (limit != null) data.put(entry.getName(), jar.readNBytes(limit + 1));
            }
        }
        GameData.convert(input, data);
        if (!server) {
            languages.translate(data);
            data.put("pack.mcmeta", META);
            data.put("assets/ic2/sounds.json", resource("legacy-sounds.json"));
        }
        for (var entry : entries.entrySet()) {
            var bytes = data.get(entry.getValue().source);
            if (bytes == null || !hash(bytes).equals(entry.getValue().hash))
                throw new IOException("IC2 import mismatch: " + entry.getKey());
        }
        Path tmp = Files.createTempFile(root, ".classic-", ".tmp");
        try {
            try (var zip = new ZipOutputStream(Files.newOutputStream(tmp))) {
                zip.setLevel(1);
                for (var row : entries.entrySet()) {
                    byte[] content = data.get(row.getValue().source);
                    if (content == null) throw new IOException("Incomplete IC2 resources");
                    ZipEntry entry = new ZipEntry(row.getKey());
                    entry.setTimeLocal(java.time.LocalDateTime.of(1980, 1, 1, 0, 0));
                    zip.putNextEntry(entry);
                    zip.write(content);
                    zip.closeEntry();
                }
            }
            if (!validate(tmp)) throw new IOException("Incomplete IC2 pack");
            try {
                Files.move(tmp, pack, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(tmp, pack, StandardCopyOption.REPLACE_EXISTING);
            }
            return Result.READY;
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
