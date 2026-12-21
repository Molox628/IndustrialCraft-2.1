package ic2.port.dynamite;

import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import java.util.Set;
import net.minecraft.core.dispenser.DispenseBehaviorIds;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

public final class DynamiteContent {
    static RegistrySupplier<DynamiteBlock> block;
    static RegistrySupplier<BlockEntityType<DynamiteBlock.Link>> links;
    static RegistrySupplier<Item> normal, sticky;
    static RegistrySupplier<EntityType<DynamiteProjectile>> thrown, adhesive;

    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("ic2", name); }

    private static Item.Properties item(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name)));
    }

    private static EntityType<DynamiteProjectile> projectile(String name, boolean sticky) {
        return EntityType.Builder.<DynamiteProjectile>of(
                        (type, level) -> new DynamiteProjectile(type, level, sticky), MobCategory.MISC)
                .sized(.5f, .5f).clientTrackingRange(10).updateInterval(1)
                .build(ResourceKey.create(Registries.ENTITY_TYPE, id(name)));
    }

    public static void register() {
        var blocks = DeferredRegister.create("ic2", Registries.BLOCK);
        var blockEntities = DeferredRegister.create("ic2", Registries.BLOCK_ENTITY_TYPE);
        var items = DeferredRegister.create("ic2", Registries.ITEM);
        var entities = DeferredRegister.create("ic2", Registries.ENTITY_TYPE);
        block = blocks.register("dynamite", () -> new DynamiteBlock(BlockBehaviour.Properties.of()
                .setId(ResourceKey.create(Registries.BLOCK, id("dynamite"))).noCollision().noOcclusion()
                .instabreak().sound(BlockSoundSets.GRASS).randomTicks().pushReaction(PushReaction.POPPED)));
        links = blockEntities.register("dynamite", () -> new BlockEntityType<>(DynamiteBlock.Link::new, Set.of(block.get())));
        normal = items.register("dynamite", () -> new DynamiteItem(item("dynamite")
                .stacksTo(16).dispensed(DispenseBehaviorIds.DEFAULT_PROJECTILE), false));
        sticky = items.register("dynamite_sticky", () -> new DynamiteItem(item("dynamite_sticky")
                .stacksTo(16).dispensed(DispenseBehaviorIds.DEFAULT_PROJECTILE), true));
        items.register("remote", () -> new RemoteItem(item("remote").stacksTo(1)));
        thrown = entities.register("dynamite", () -> projectile("dynamite", false));
        adhesive = entities.register("dynamite_sticky", () -> projectile("dynamite_sticky", true));
        blocks.register();
        blockEntities.register();
        items.register();
        entities.register();
    }

    private DynamiteContent() {}
}
