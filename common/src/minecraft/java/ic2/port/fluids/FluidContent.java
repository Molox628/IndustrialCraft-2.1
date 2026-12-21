package ic2.port.fluids;

import dev.architectury.core.fluid.SimpleArchitecturyFluidAttributes;
import dev.architectury.registry.CreativeTabRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.dispenser.DispenseBehaviorIds;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.Fluid;

public final class FluidContent {
    private static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create("ic2", Registries.FLUID);
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create("ic2", Registries.BLOCK);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create("ic2", Registries.ITEM);
    private static final Map<FluidKind, Entry> ENTRIES = new EnumMap<>(FluidKind.class);
    static RegistrySupplier<Block> basalt;

    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("ic2", name); }
    private static Item.Properties item(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name)));
    }
    private static void blockItem(String name, Supplier<? extends Block> block) {
        ITEMS.register(name, () -> new BlockItem(block.get(), item(name).useBlockDescriptionPrefix()));
    }

    /** 26.4 has one fluid registry entry containing the source and all flow states. */
    private static final class Entry {
        final FluidKind kind;
        final RegistrySupplier<IndustrialLiquid> block;
        final Supplier<Item> bucket;
        private IndustrialFluid fluid;

        Entry(FluidKind kind) {
            this.kind = kind;
            FLUIDS.register(kind.path, this::fluid);
            block = BLOCKS.register(kind.path, () -> new IndustrialLiquid(fluid(),
                    BlockBehaviour.Properties.ofFullCopy(Blocks.WATER)
                            .setId(ResourceKey.create(Registries.BLOCK, id(kind.path)))
                            .lightLevel(state -> kind.light).noLootTable()));
            blockItem(kind.path, block);
            String name = kind.path + "_bucket";
            bucket = kind == FluidKind.MILK ? () -> Items.MILK_BUCKET
                    : ITEMS.register(name, () -> new BucketItem(fluid(), item(name)
                            .stacksTo(1).craftRemainder(Items.BUCKET).dispensed(DispenseBehaviorIds.FILLED_BUCKET)));
        }

        // The block and the fluid registries need the same instance even if the block binds first.
        synchronized IndustrialFluid fluid() {
            if (fluid == null) {
                var properties = SimpleArchitecturyFluidAttributes.of(this::fluid)
                        .block(block).bucketItem(() -> Optional.of(bucket.get()))
                        .convertToSource(false).tickDelay(kind.tickDelay()).luminosity(kind.light)
                        .sourceTexture(id(kind.texture(false))).flowingTexture(id(kind.texture(true)))
                        .color(0xffffffff);
                fluid = new IndustrialFluid(kind, properties);
            }
            return fluid;
        }
    }

    public static void register() {
        UniversalCell.register(ITEMS, item("universal_cell"));
        for (var kind : FluidKind.values()) ENTRIES.put(kind, new Entry(kind));
        basalt = BLOCKS.register("basalt", () -> new Block(BlockBehaviour.Properties.of()
                .setId(ResourceKey.create(Registries.BLOCK, id("basalt"))).strength(20, 45).requiresCorrectToolForDrops()));
        blockItem("basalt", basalt);
        FLUIDS.register();
        BLOCKS.register();
        ITEMS.register();
        WorldCells.register();
        for (var item : ITEMS) {
            if (!item.getId().getPath().endsWith("_bucket")) continue;
            CreativeTabRegistry.append(ResourceKey.create(Registries.CREATIVE_MODE_TAB,
                    Identifier.withDefaultNamespace("tools_and_utilities")), item);
        }
    }

    public static Fluid fluid(FluidKind kind) { return ENTRIES.get(kind).fluid(); }
    public static FluidKind kind(Fluid fluid) { return fluid instanceof IndustrialFluid liquid ? liquid.kind : null; }
    public static boolean rises(Fluid fluid) { return fluid instanceof IndustrialFluid liquid && liquid.kind.rises(); }

    /** BlocksItems assigned Material.WATER to the thirteen non-rising fluids, including biogas. */
    public static boolean waterMaterial(Fluid fluid) {
        var kind = kind(fluid);
        return kind != null && !kind.rises();
    }

    /** Preserve the vanilla water check and extend it only for IC2 projectiles, without changing fluid tags. */
    public static boolean inWaterMaterial(Entity entity) {
        if (entity.isInWater()) return true;
        var level = entity.level();
        var box = entity.getFluidInteractionBox();
        for (var pos : BlockPos.betweenClosed(box)) {
            if (!level.isLoaded(pos)) continue;
            var fluid = level.getFluidState(pos);
            if (waterMaterial(fluid.getType()) && box.minY < pos.getY() + fluid.getHeight(level, pos)) return true;
        }
        return false;
    }

    private FluidContent() {}
}
