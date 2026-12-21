package ic2probe;

import ic2.port.IndustrialTab;
import ic2.port.catalog.CreativeCatalog;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;

/** Inspect the authoritative open menu on the integrated server. No actual transfer is requested. */
final class SlotProbe implements AutoCloseable {
    private final PrintWriter output;
    private final List<ItemStack> samples;
    private CompletableFuture<List<String>> pending;

    SlotProbe(Minecraft mc) throws IOException {
        CreativeModeTabs.tryRebuildTabContents(mc.level.enabledFeatures(),true,mc.level.registryAccess());
        var items=BuiltInRegistries.CREATIVE_MODE_TAB.getOptional(IndustrialTab.ID).orElseThrow().getDisplayItems();
        samples=items.stream().map(ItemStack::copy).toList();
        if (samples.size()!=CreativeCatalog.STACKS.size()) throw new IllegalStateException("creative stack count");
        for (int i=0;i<samples.size();i++) {
            String id=BuiltInRegistries.ITEM.getKey(samples.get(i).getItem()).toString();
            if (!id.equals(CreativeCatalog.STACKS.get(i).id())) throw new IllegalStateException("creative stack "+i+" "+id);
        }
        output=new PrintWriter(Files.newBufferedWriter(Path.of("slot-rules.tsv")));
        output.println("machine\tslot\tx\ty\tclass\tactive\ttake\tlimit\taccepted\terrors");
    }

    void query(Minecraft mc,String machine) {
        if (pending!=null) throw new IllegalStateException("another query in progress");
        var server=mc.getSingleplayerServer();
        var uuid=mc.player.getUUID();
        int id=mc.player.containerMenu.containerId;
        pending=server.submit(()->{
            var player=server.getPlayerList().getPlayer(uuid);
            if (player==null || player.containerMenu.containerId!=id || !player.containerMenu.stillValid(player))
                throw new IllegalStateException("server menu changed during "+machine);
            return inspect(player,machine);
        });
    }

    boolean finish() {
        if (pending==null || !pending.isDone()) return false;
        pending.join().forEach(output::println);
        output.flush();
        pending=null;
        return true;
    }

    private List<String> inspect(Player player,String machine) {
        var rows=new ArrayList<String>();
        var slots=player.containerMenu.slots;
        for (int i=0;i<slots.size();i++) {
            var slot=slots.get(i);
            if (slot.container==player.getInventory()) continue;
            var yes=new StringJoiner(",");
            var errors=new StringJoiner(",");
            for (int j=0;j<samples.size();j++) {
                try {
                    if (slot.mayPlace(samples.get(j).copy())) yes.add(Integer.toString(j));
                } catch (RuntimeException bad) {
                    errors.add(j+"/"+bad.getClass().getSimpleName());
                }
            }
            rows.add(machine+"\t"+i+"\t"+slot.x+"\t"+slot.y+"\t"+slot.getClass().getSimpleName()
                    +"\t"+slot.isActive()+"\t"+slot.mayPickup(player)+"\t"+slot.getMaxStackSize()+"\t"+yes+"\t"+errors);
        }
        return rows;
    }
    @Override public void close() { output.close(); }
}
