package ic2.port.handheld;

import ic2.port.EnergyNetwork;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;

/** GuiToolMeter and GuiToolScanner share the held-slot lock and a read-only display. */
final class InstrumentMenu extends HeldMenu {
    final MeterReadout meter;
    private final MeterTarget target;
    private final int[] results;
    private boolean disconnected;

    InstrumentMenu(int id, Inventory player, int code, ItemStack tool, MeterTarget target) {
        super(HandheldContent.instrument.get(), id, player, code & 63, tool, 0);
        this.target = target;
        meter = (code & 64) == 0 ? null : new MeterReadout();
        results = meter == null ? new int[4 * OreScanner.LIMIT] : null;
        // The legacy containers passed 231 and 218 to addPlayerInventorySlots (one more than the GUI).
        addStandardInventorySlots(player, 8, meter == null ? 149 : 136);
        addDataSlots(new ContainerData() {
            @Override public int getCount() { return meter == null ? results.length : MeterReadout.FIELDS; }
            @Override public int get(int index) { return meter == null ? results[index] : meter.word(index); }
            @Override public void set(int index, int value) {
                if (meter == null) results[index] = value & 65535;
                else meter.word(index, value);
            }
        });
    }

    void found(List<OreScanner.Result> ores) {
        for (int index = 0; index < ores.size(); index++) {
            var row = ores.get(index);
            int id = BuiltInRegistries.ITEM.getId(row.item());
            results[index * 4] = id & 65535;
            results[index * 4 + 1] = id >>> 16;
            results[index * 4 + 2] = row.count() & 65535;
            results[index * 4 + 3] = row.count() >>> 16;
        }
    }
    ItemStack display(int index) {
        var item = BuiltInRegistries.ITEM.byId(results[index * 4] | results[index * 4 + 1] << 16);
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }
    int count(int index) { return results[index * 4 + 2] | results[index * 4 + 3] << 16; }

    @Override public boolean stillValid(Player player) {
        return !disconnected && super.stillValid(player) && (target == null || target.valid(player));
    }
    @Override public boolean clickMenuButton(Player player, int button) {
        return target != null && authorized(player) && meter.select(button);
    }
    @Override public void broadcastChanges() {
        if (target != null && authorized(owner)) {
            EnergyNetwork.measure(target.level(), owner, target.pos(), sample -> {
                if (!authorized(owner)) return;
                if (sample == null) disconnected = true;
                else meter.sample(sample);
            });
        }
        super.broadcastChanges();
    }
}
