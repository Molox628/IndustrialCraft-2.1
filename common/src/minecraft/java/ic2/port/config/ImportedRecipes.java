package ic2.port.config;

import ic2.port.assets.GameData;
import java.io.InputStream;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.AbstractPackMetadataResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackCompatibility;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.world.flag.FeatureFlagSet;

/** Read-only base recipes. A world's own data packs still take priority. */
public final class ImportedRecipes extends AbstractPackMetadataResources implements PackResources, Pack.ResourcesSupplier {
    private static final String ROOT = "data/ic2/";
    private final GameData data;

    private ImportedRecipes(PackLocationInfo info) {
        super(info);
        data = GameData.current();
    }

    public static Pack create() {
        var title = Component.literal("ic2.1");
        var location = new PackLocationInfo("ic2/recipes", title, PackSource.BUILT_IN, java.util.Optional.empty());
        return new Pack(location, new ImportedRecipes(location),
                new Pack.Metadata(title, PackCompatibility.COMPATIBLE, FeatureFlagSet.of(), java.util.List.of()),
                new PackSelectionConfig(true, Pack.Position.BOTTOM, true));
    }

    @Override public IoSupplier<InputStream> getResource(PackType type, Identifier name) {
        if (type != PackType.SERVER_DATA || !"ic2".equals(name.getNamespace())) return null;
        String path = ROOT + name.getPath();
        return data.paths().contains(path) ? () -> data.open(path) : null;
    }
    @Override public void listResources(PackType type, String namespace, String prefix, ResourceOutput output) {
        if (type != PackType.SERVER_DATA || !"ic2".equals(namespace)) return;
        String start = ROOT + prefix;
        for (String path : data.paths()) {
            if (path.startsWith(start)) {
                var id = Identifier.fromNamespaceAndPath("ic2", path.substring(ROOT.length()));
                output.accept(id, () -> data.open(path));
            }
        }
    }
    @Override public Set<String> getNamespaces(PackType type) {
        return type == PackType.SERVER_DATA ? Set.of("ic2") : Set.of();
    }
    @Override public IoSupplier<InputStream> getRootResource(String... path) { return null; }
    @Override public PackResources openMetadata(PackLocationInfo location) { return this; }
    @Override public Stream<PackResources> openResources(PackLocationInfo location, Pack.Metadata metadata) {
        return Stream.of(this);
    }
    @Override public void close() {}
}
