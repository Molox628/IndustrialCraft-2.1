package ic2test.world;

import com.mojang.serialization.JsonOps;
import dev.architectury.event.events.common.CommandRegistrationEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

/** Check the actual server registry and rolled contents before and after a resource reload. */
final class ChestProbe {
    private static LootTable previous;
    private static int iteration;
    private static final List<String> rows=new ArrayList<>(List.of(
            "iteration\tvanilla\tpools\tsamples\tore\tshard\titem_types"));

    static void register() {
        CommandRegistrationEvent.EVENT.register((dispatcher,build,selection) ->
            dispatcher.register(Commands.literal("ic2_check_chests").executes(context -> {
                try {
                    var server=context.getSource().getServer();
                    var current=server.reloadableRegistries().getLootTable(BuiltInLootTables.SIMPLE_DUNGEON);
                    if (current==previous) return 0;
                    verify(context.getSource().getLevel());
                    previous=current;
                    context.getSource().sendSuccess(() -> Component.literal("IC2_CHESTS_PASS_"+iteration),false);
                    return 1;
                } catch (Exception | AssertionError e) {
                    e.printStackTrace();
                    context.getSource().sendFailure(Component.literal("IC2_CHESTS_FAIL "+e));
                    return 0;
                }
            })));
    }

    // This sample is separate from the repeated seeded rolls below. Open untouched monster
    // room chests, with the loot table and seed assigned by natural feature generation.
    static ItemStack firstIridium(LateGame game) throws IOException {
        var audit=new ArrayList<String>();
        audit.add("x\ty\tz\tseed\titem\tcount");
        try {
            for (int radius=0;radius<=14;radius++) {
                for (int x=-radius;x<=radius;x++) for (int z=-radius;z<=radius;z++) {
                    if (Math.max(Math.abs(x),Math.abs(z))!=radius) continue;
                    if (radius>game.radius) game.note("survey","extra_dungeon_chunks",1);
                    var chunk=game.level.getChunk(x,z);
                    var tiles=new ArrayList<>(chunk.getBlockEntities().values());
                    tiles.sort(java.util.Comparator.comparing(BlockEntity::getBlockPos));
                    for (var tile:tiles) {
                        if (!(tile instanceof RandomizableContainer chest)
                                || !BuiltInLootTables.SIMPLE_DUNGEON.equals(chest.getLootTable())) continue;
                        var pos=tile.getBlockPos();
                        String prefix=pos.getX()+"\t"+pos.getY()+"\t"+pos.getZ()+"\t"+chest.getLootTableSeed()+"\t";
                        chest.unpackLootTable(null);
                        if (chest.getLootTable()!=null) throw new AssertionError("Not opened "+pos);
                        game.note("survey","monster_room_chests",1);
                        for (int i=0;i<chest.getContainerSize();i++) {
                            var stack=chest.getItem(i);
                            String item=NaturalProgression.id(stack);
                            if (!item.equals("ic2:iridium_ore") && !item.equals("ic2:iridium_shard")) continue;
                            audit.add(prefix+item+"\t"+stack.getCount());
                            return chest.removeItem(i,1);
                        }
                        audit.add(prefix+"-\t0");
                    }
                }
            }
            throw new AssertionError("No natural iridium in "+(audit.size()-1)+" monster room chests");
        } finally {
            Files.write(Path.of("late-dungeons.tsv"),audit);
        }
    }

    private static void verify(ServerLevel level) throws IOException {
        var registries=level.getServer().reloadableRegistries();
        var ops=registries.lookup().createSerializationContext(JsonOps.INSTANCE);
        var params=new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN,Vec3.ZERO)
                .create(LootContextParamSets.CHEST);
        var expected=Files.readAllLines(Path.of("loot.scratch"));
        int checked=0;
        iteration++;
        for (var key:BuiltInLootTables.all()) {
            var vanilla=key.identifier().getPath();
            if (!vanilla.startsWith("chests/")) continue;
            var table=registries.getLootTable(key);
            var json=LootTable.DIRECT_CODEC.encodeStart(ops,table).getOrThrow().getAsJsonObject();
            String path=vanilla.equals("chests/village/village_weaponsmith")?"chests/village_blacksmith":vanilla;
            String target="ic2:"+path;
            int references=json.toString().split("ic2:chests/",-1).length-1;
            if (!expected.contains(target)) {
                if (references!=0) throw new AssertionError("Unrelated IC2 pool in "+key);
                continue;
            }
            if (references!=1 || !json.toString().contains(target)
                    || json.getAsJsonArray("pools").size()<2)
                throw new AssertionError("Wrong IC2 references in "+key+" count="+references);
            int ore=0,shards=0;
            var observed=new java.util.TreeSet<String>();
            for (int seed=1;seed<=512;seed++) {
                for (var stack:table.getRandomItems(params,seed)) {
                    String item=NaturalProgression.id(stack);
                    if (item.startsWith("ic2:")) observed.add(item);
                    if (item.equals("ic2:iridium_ore")) ore+=stack.getCount();
                    if (item.equals("ic2:iridium_shard")) shards+=stack.getCount();
                }
            }
            boolean direct=path.endsWith("simple_dungeon")||path.contains("stronghold_");
            boolean bonus=path.endsWith("spawn_bonus_chest");
            if ((ore>0)!=direct || (shards>0)==bonus || observed.isEmpty())
                throw new AssertionError(vanilla+" drops "+observed);
            rows.add(iteration+"\t"+vanilla+"\t"+references+"\t512\t"+ore+"\t"+shards+"\t"+String.join(",",observed));
            checked++;
        }
        if (checked!=12) throw new AssertionError("Only "+checked+" chest tables");
        Files.write(Path.of("late-chests.tsv"),rows);
    }
}
