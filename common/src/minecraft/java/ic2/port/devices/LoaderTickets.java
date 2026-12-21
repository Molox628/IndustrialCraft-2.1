package ic2.port.devices;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** Vanilla deduplicates equal ticket types at a position. Don't remove a neighbour's overlapping ticket. */
final class LoaderTickets {
    private static final Map<ServerLevel,Map<ChunkPos,Set<Long>>> OWNERS=new WeakHashMap<>();
    private static final int RADIUS=2;
    private final Set<ChunkPos> held=new HashSet<>();
    private boolean dirty=true;

    void invalidate() { dirty=true; }

    void update(ServerLevel level,BlockPos pos,LoaderGrid grid,boolean active) {
        if (!active) {
            release(level,pos,true);
            return;
        }
        if (!dirty && !held.isEmpty() && level.getGameTime()%20!=0) return;
        var desired=new HashSet<ChunkPos>();
        var center=ChunkPos.containing(pos);
        grid.each((x,z)->desired.add(new ChunkPos(center.x()+x,center.z()+z)));
        if (dirty) {
            for (var chunk : held) if (!desired.contains(chunk)) remove(level,pos,chunk,true);
            held.retainAll(desired);
            dirty=false;
        }
        var owners=OWNERS.computeIfAbsent(level,_level->new HashMap<>());
        for (var chunk : desired) {
            if (held.add(chunk)) owners.computeIfAbsent(chunk,_chunk->new HashSet<>()).add(pos.asLong());
            level.getChunkSource().addTicketWithRadius(DeviceContent.tickets.get(),chunk,RADIUS);
        }
    }

    void release(ServerLevel level,BlockPos pos,boolean remove) {
        for (var chunk : held) remove(level,pos,chunk,remove);
        held.clear();
    }

    private static void remove(ServerLevel level,BlockPos pos,ChunkPos chunk,boolean remove) {
        var owners=OWNERS.get(level);
        if (owners==null) return;
        var sources=owners.get(chunk);
        if (sources==null || !sources.remove(pos.asLong()) || !sources.isEmpty()) return;
        owners.remove(chunk);
        if (owners.isEmpty()) OWNERS.remove(level);
        if (remove) level.getChunkSource().removeTicketWithRadius(DeviceContent.tickets.get(),chunk,RADIUS);
    }
}
