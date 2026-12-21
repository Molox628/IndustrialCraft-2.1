package ic2.port.handheld;

import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;

final class BoxMenu extends HeldMenu {
    final BoxRules rules;

    /**
     * Earlier builds used a larger inventory. Only the server calls this, after it
     * has verified the opening hand. Preserve existing positions, move complete
     * stacks to vacant slots in order and leave the overflow for the next open.
     * A single component replacement commits both sides of every move.
     */
    static BoxMenu open(int id, Inventory player, int code, ItemStack tool) {
        int visible = BoxRules.values()[code >>> 6].size;
        var saved = tool.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
        if (saved.size() > visible) {
            var contents = NonNullList.withSize(saved.size(), ItemStack.EMPTY);
            saved.copyInto(contents);
            int next = 0;
            boolean changed = false;
            for (int old = visible; old < contents.size(); old++) {
                if (contents.get(old).isEmpty()) continue;
                while (next < visible && !contents.get(next).isEmpty()) next++;
                if (next == visible) break;
                var moved = contents.set(old, ItemStack.EMPTY);
                contents.set(next++, moved);
                changed = true;
            }
            if (changed) {
                tool.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(contents));
                player.setChanged();
            }
        }
        return new BoxMenu(id, player, code, tool);
    }

    BoxMenu(int id, Inventory player, int code, ItemStack tool) {
        super(HandheldContent.box.get(), id, player, code & 63, tool, BoxRules.values()[code >>> 6].size);
        rules = BoxRules.values()[code >>> 6];
        for (int i = 0; i < rules.size; i++) {
            addSlot(new Slot(cargo, i, rules.x(i), rules.y(i), Slot.Section.CONTAINER) {
                @Override public boolean mayPlace(ItemStack stack) {
                    if (stack.isEmpty() || nested(stack)) return false;
                    var key = BuiltInRegistries.ITEM.getKey(stack.getItem());
                    int mode = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                            .copyTag().getIntOr("ic2Mode", 0);
                    return rules.accepts(key.toString(), mode);
                }
            });
        }
        addStandardInventorySlots(player, 8, 84);
    }

}
