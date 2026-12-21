package ic2.port.transport;

import java.util.function.BiConsumer;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.world.level.block.Block;

/** Original PlatformClient tint table shared between loader-specific block color events. */
public final class BoxColors {
    private BoxColors() {}

    public static void register(BiConsumer<BlockTintSource,Block> registry) {
        var leaves = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(
                net.minecraft.resources.Identifier.fromNamespaceAndPath("ic2","rubber_leaves")).orElseThrow();
        registry.accept(state -> 0xff000000 | 6723908, leaves);
        TransportContent.PIPES.values().forEach(block -> {
            var pipe = (TransportContent.Pipe) block.get();
            registry.accept(state -> pipe.tint, pipe);
        });
        TransportContent.BOXES.forEach((name,block) -> {
            int rgb = switch (name) {
                case "wooden_storage_box" -> 10454093;
                case "iron_storage_box" -> 13158600;
                case "bronze_storage_box" -> 16744448;
                case "steel_storage_box" -> 8421504;
                default -> 16777215;
            };
            registry.accept(state -> 0xff000000 | rgb, block.get());
        });
    }
}
