package ic2.port.handheld;

import ic2.port.mining.ValuableOres;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;

/** ItemScanner scans a cube, counting the picked ore first and only falling back to normal drops. */
final class OreScanner {
    record Result(Item item, int count) {}
    static final int LIMIT = 10;

    static List<Result> scan(ServerLevel world, BlockPos center, int radius) {
        if (radius != 6 && radius != 12) throw new IllegalArgumentException("Invalid scanner range");
        var ores = new ValuableOres();
        var counts = new HashMap<Item, Integer>();
        var min = center.offset(-radius, -radius, -radius);
        var max = center.offset(radius, radius, radius);
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (!world.isLoaded(pos) || !world.isInWorldBounds(pos)) continue;
            var state = world.getBlockState(pos);
            for (var item : ores.sample(world, pos, state))
                if (!item.isEmpty()) counts.merge(item.getItem(), item.getCount(), Integer::sum);
        }
        return counts.entrySet().stream().map(e -> new Result(e.getKey(), e.getValue()))
                .sorted(Comparator.comparingInt(Result::count).reversed()
                        .thenComparing(r -> BuiltInRegistries.ITEM.getKey(r.item()).toString()))
                .limit(LIMIT).toList();
    }
    private OreScanner() {}
}
