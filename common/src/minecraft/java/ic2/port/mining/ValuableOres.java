package ic2.port.mining;

import ic2.port.config.ExperimentalConfig;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** A single OD/OV scan. No chunks, loot or config are retained across scans. */
public final class ValuableOres {
    private static final Identifier ORES = Identifier.fromNamespaceAndPath("c", "ores");
    private static final TagKey<Block> ORE_BLOCKS = TagKey.create(Registries.BLOCK, ORES);
    private static final TagKey<Item> ORE_ITEMS = TagKey.create(Registries.ITEM, ORES);
    private final OreSelection extra;
    private final List<TagKey<Block>> blockTags;
    private final List<TagKey<Item>> itemTags;
    private final IdentityHashMap<BlockState, List<ItemStack>> rock = new IdentityHashMap<>();

    public ValuableOres() {
        extra = OreSelection.parse(ExperimentalConfig.text("misc/additionalValuableOres", ""));
        var ids = extra.tags().stream().map(Identifier::tryParse).filter(Objects::nonNull).toList();
        blockTags = ids.stream().map(id -> TagKey.create(Registries.BLOCK, id)).toList();
        itemTags = ids.stream().map(id -> TagKey.create(Registries.ITEM, id)).toList();
    }

    /** Picks are checked first. Only the caller reads these stacks, never place them in inventory. */
    public List<ItemStack> sample(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir()) return List.of();
        // A fully underground OV survey has 15,625 positions. Reuse the result only for
        // ordinary, uniform stone, never for a random ore, block entity or modded block.
        if (state.is(Blocks.STONE) || state.is(Blocks.DEEPSLATE) || state.is(Blocks.NETHERRACK)
                || state.is(Blocks.END_STONE)) {
            var cached = rock.get(state);
            if (cached != null) return cached;
            var result = inspect(level, pos, state);
            rock.put(state, result);
            return result;
        }
        return inspect(level, pos, state);
    }

    private List<ItemStack> inspect(ServerLevel level, BlockPos pos, BlockState state) {
        ItemStack pick = state.getCloneItemStack(level, pos, false);
        if (!pick.isEmpty()) {
            if (state.is(BlockTags.ORES) || state.is(ORE_BLOCKS) || valuable(pick)) return List.of(pick);
            for (var tag : blockTags) if (state.is(tag)) return List.of(pick);
        }
        // Do not query container drops. A scanner must not expose another player's inventory.
        if (state.hasBlockEntity()) return List.of();
        var drops = Block.getDrops(state, level, pos, null, null, ItemStack.EMPTY);
        for (var item : drops) if (valuable(item)) return drops;
        return List.of();
    }

    private boolean valuable(ItemStack stack) {
        if (stack.isEmpty()) return false;
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        for (var tag : itemTags) if (stack.is(tag)) return true;
        return id.getPath().endsWith("_ore") || stack.is(ORE_ITEMS) || extra.items().contains(id.toString())
                || Block.byItem(stack.getItem()).defaultBlockState().is(BlockTags.ORES);
    }
}
