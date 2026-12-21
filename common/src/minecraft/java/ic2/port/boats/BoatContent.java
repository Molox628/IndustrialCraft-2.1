package ic2.port.boats;

import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import java.util.EnumMap;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;

public final class BoatContent {
    static final EnumMap<Hull, RegistrySupplier<EntityType<IndustrialBoat>>> TYPES = new EnumMap<>(Hull.class);
    private static final EnumMap<Hull, RegistrySupplier<Item>> ITEMS = new EnumMap<>(Hull.class);
    static RegistrySupplier<Item> damaged;

    private static Item.Properties item(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("ic2", name)));
    }

    public static void register() {
        var items = DeferredRegister.create("ic2", Registries.ITEM);
        var entities = DeferredRegister.create("ic2", Registries.ENTITY_TYPE);
        damaged = items.register(Hull.DAMAGED, () -> new Item(item(Hull.DAMAGED)));
        for (Hull hull : Hull.values()) {
            ITEMS.put(hull, items.register(hull.name, () -> new LaunchItem(hull)));
            TYPES.put(hull, entities.register(hull.name, () -> type(hull)));
        }
        entities.register();
        items.register();
    }

    private static EntityType<IndustrialBoat> type(Hull hull) {
        // Same dimensions, tracking, save and summon flags as an oak boat. IC2 entities
        // have no entry in the vanilla DataFixer schema queried by EntityType.Builder.
        return new EntityType<>((type, level) -> new IndustrialBoat(type, level, hull, ITEMS.get(hull)),
                MobCategory.MISC, true, true, hull == Hull.ELECTRIC, true, BlockTags.DEFAULT_IMMUNE_TO,
                EntityTypes.OAK_BOAT.getDimensions(), 1, 10, 3, "entity.ic2." + hull.name,
                Optional.empty(), FeatureFlags.VANILLA_SET, true, true);
    }

    private static final class LaunchItem extends Item {
        private final Hull hull;
        LaunchItem(Hull hull) {
            super(hull == Hull.ELECTRIC ? item(hull.name).fireResistant() : item(hull.name));
            this.hull = hull;
        }

        @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
            var hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
            if (hit.getType() != HitResult.Type.BLOCK) return InteractionResult.PASS;
            var eye = player.getEyePosition();
            var ray = player.getBoundingBox().expandTowards(hit.getLocation().subtract(eye)).inflate(1);
            for (var other : level.getEntities(player, ray, entity -> entity.isPickable() && !entity.isSpectator()))
                if (other.getBoundingBox().inflate(other.getPickRadius()).contains(eye)) return InteractionResult.PASS;
            var pos = hit.getBlockPos();
            var stack = player.getItemInHand(hand);
            if (!level.mayInteract(player, pos) || !player.mayUseItemAt(pos, hit.getDirection(), stack))
                return InteractionResult.FAIL;
            if (level.getBlockState(pos).is(Blocks.SNOW)) pos = pos.below();
            var boat = new IndustrialBoat(TYPES.get(hull).get(), level, hull, ITEMS.get(hull));
            boat.snapTo(pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5, Hull.placementYaw(player.getYRot()), 0);
            // 1.12.2 func_72321_a expands toward the negative axes. In particular the keel
            // checks the top tenth of the launch block, so a full dry block stops placement.
            if (!level.noCollision(boat, boat.getBoundingBox().expandTowards(-.1, -.1, -.1))) return InteractionResult.PASS;
            if (level instanceof ServerLevel server) {
                if (!server.addFreshEntity(boat)) return InteractionResult.FAIL;
                stack.consume(1, player);
            }
            return InteractionResult.SUCCESS;
        }
    }

    private BoatContent() {}
}
