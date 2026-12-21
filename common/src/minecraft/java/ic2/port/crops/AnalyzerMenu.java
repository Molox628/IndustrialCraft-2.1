package ic2.port.crops;

import dev.architectury.registry.menu.MenuRegistry;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import ic2.port.energy.EnergizedItem;
import ic2.port.handheld.HeldMenu;
import ic2.port.energy.StorageSlots;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Three slots live in the held analyzer. On the server each change is committed before the next click. */
final class AnalyzerMenu extends HeldMenu {
    static RegistrySupplier<MenuType<AnalyzerMenu>> type;
    private int lastTick;

    static void register() {
        var menus = DeferredRegister.create("ic2", Registries.MENU);
        type = menus.register("cropnalyzer", () -> MenuRegistry.ofExtended(
                (id, player, slot) -> new AnalyzerMenu(id, player, slot, null), ByteBufCodecs.VAR_INT));
        menus.register();
    }
    AnalyzerMenu(int id, Inventory player, int slot, ItemStack tool) {
        super(type.get(), id, player, slot, tool, 3);
        // addSlotListener broadcasts immediately on opening. Reopening in one tick must not
        // trigger extra battery transfers or seed analysis before the next player tick.
        lastTick = owner.tickCount;
        addSlot(new Slot(cargo, 0, 8, 7, Slot.Section.CONTAINER) {
            @Override public boolean mayPlace(ItemStack stack) {
                return !nested(stack) && SeedBag.read(stack) != null;
            }
        });
        addSlot(new Slot(cargo, 1, 41, 7, Slot.Section.CONTAINER) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
        });
        addSlot(new Slot(cargo, 2, 152, 7, Slot.Section.CONTAINER) {
            @Override public boolean mayPlace(ItemStack stack) {
                return !nested(stack) && StorageSlots.accepts(1, stack, Integer.MAX_VALUE);
            }
        });
        addStandardInventorySlots(player, 8, 141);
    }

    @Override public void broadcastChanges() {
        if (tool != null && authorized(owner) && owner.tickCount != lastTick) {
            lastTick = owner.tickCount;
            process();
        }
        super.broadcastChanges();
    }

    /** The original charges first, then discharges up to the scan cost even if this attempt falls short. */
    private void process() {
        var battery = cargo.getItem(2);
        int room = ((Cropnalyzer)tool.getItem()).capacity() - EnergizedItem.charge(tool);
        if (room > 0 && !battery.isEmpty() && getSlot(2).mayPlace(battery)) {
            int supplied = StorageSlots.discharge(battery, Integer.MAX_VALUE, room);
            if (EnergizedItem.addCraftingCharge(tool, supplied) > 0) cargo.setChanged();
        }
        if (!cargo.getItem(1).isEmpty()) return;
        var input = cargo.getItem(0);
        var seed = SeedBag.read(input);
        if (seed == null || input.getCount() != 1 || nested(input)) return;
        int cost = seed.scanCost();
        int payment = Math.min(cost, EnergizedItem.charge(tool));
        if (payment > 0) {
            if (!EnergizedItem.consume(tool, payment)) return;
            owner.getInventory().setChanged();
        }
        if (payment < cost) return;
        var result = input.copy();
        if (cost > 0) SeedBag.write(result, seed.analyze());
        cargo.setItem(0, ItemStack.EMPTY);
        cargo.setItem(1, result);
    }
}
