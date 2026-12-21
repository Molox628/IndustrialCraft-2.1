package ic2.port.client;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

/** Provide one original placeholder for the atlas until the user imports the full pack. */
final class PendingResources extends AbstractPackMetadataResources implements PackResources, Pack.ResourcesSupplier {
    private final Set<Identifier> sprites;
    private final IoSupplier<InputStream> icon;
    private final Map<Identifier, IoSupplier<InputStream>> languages = new HashMap<>();

    private PendingResources(PackLocationInfo location, Set<Identifier> sprites, byte[] bytes, Map<String, byte[]> labels) {
        super(location);
        this.sprites = sprites;
        icon = () -> new ByteArrayInputStream(bytes);
        labels.forEach((path, json) -> languages.put(Identifier.fromNamespaceAndPath("ic2", path),
                () -> new ByteArrayInputStream(json)));
    }

    static Pack create(Set<Identifier> sprites, Map<String, byte[]> labels) throws IOException {
        var title = Component.translatable("ic2.setup.title");
        var location = new PackLocationInfo("ic2/pending", title, PackSource.BUILT_IN, Optional.empty());
        try (var stream = PendingResources.class.getResourceAsStream("/ic2/pending.png")) {
            if (stream == null) throw new IOException("Missing IC2 placeholder");
            return new Pack(location, new PendingResources(location, sprites, stream.readAllBytes(), labels),
                    new Pack.Metadata(title, PackCompatibility.COMPATIBLE, FeatureFlagSet.of(), List.of()),
                    new PackSelectionConfig(true, Pack.Position.BOTTOM, true));
        }
    }

    @Override public IoSupplier<InputStream> getResource(PackType type, Identifier name) {
        if (type != PackType.CLIENT_RESOURCES) return null;
        return sprites.contains(name) ? icon : languages.get(name);
    }

    @Override public void listResources(PackType type, String namespace, String prefix, ResourceOutput output) {
        if (type != PackType.CLIENT_RESOURCES || !namespace.equals("ic2")) return;
        languages.forEach((id, data) -> {
            if (id.getPath().startsWith(prefix)) output.accept(id, data);
        });
        for (var id : sprites) if (id.getPath().startsWith(prefix)) output.accept(id, icon);
    }

    @Override public Set<String> getNamespaces(PackType type) {
        return type == PackType.CLIENT_RESOURCES ? Set.of("ic2") : Set.of();
    }
    @Override public IoSupplier<InputStream> getRootResource(String... path) { return null; }
    @Override public PackResources openMetadata(PackLocationInfo location) { return this; }
    @Override public Stream<PackResources> openResources(PackLocationInfo location, Pack.Metadata metadata) {
        return Stream.of(this);
    }
    @Override public void close() {}
}
