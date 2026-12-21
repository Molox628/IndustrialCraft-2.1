package ic2.port.worldgen;

import dev.architectury.event.events.common.LootEvent;
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.NestedLootTable;

import static net.minecraft.world.level.storage.loot.BuiltInLootTables.*;

/** Ic2Loot adds one extra pool to each matching vanilla table, including on data pack reload. */
public final class ChestLoot {
    private static final Set<ResourceKey<LootTable>> TABLES = Set.of(
            ABANDONED_MINESHAFT, DESERT_PYRAMID, END_CITY_TREASURE, IGLOO_CHEST, JUNGLE_TEMPLE,
            NETHER_BRIDGE, SIMPLE_DUNGEON, SPAWN_BONUS_CHEST, STRONGHOLD_CORRIDOR,
            STRONGHOLD_CROSSING, STRONGHOLD_LIBRARY, VILLAGE_WEAPONSMITH);

    private ChestLoot() {}

    public static void register() {
        LootEvent.MODIFY_LOOT_TABLE.register((lookup, key, table, builtin) -> {
            if (!TABLES.contains(key)) return;
            // WeaponSmithChestLootTableFix renamed the village loot table after 1.12.
            String path = key.equals(VILLAGE_WEAPONSMITH) ? "chests/village_blacksmith" : key.identifier().getPath();
            var pool = ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath("ic2", path));
            table.addPool(LootPool.lootPool().add(NestedLootTable.lootTableReference(lookup.getOrThrow(pool))));
        });
    }
}
