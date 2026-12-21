package ic2.port.equipment;

import net.minecraft.world.item.ItemStack;

/** IC2 setNoRepair. The damage field can represent fuel burnup, heat or breeding progress. */
public interface NoVanillaRepair {
    static boolean blocked(ItemStack first, ItemStack second) {
        return first.getItem() instanceof NoVanillaRepair && second.is(first.getItem());
    }
}
