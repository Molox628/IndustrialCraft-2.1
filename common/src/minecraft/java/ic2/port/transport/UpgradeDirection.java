package ic2.port.transport;

import com.mojang.serialization.MapCodec;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemStack;

/** ItemUpgradeModule selected a face from dir. A missing or invalid direction has no arrow. */
public record UpgradeDirection() implements RangeSelectItemModelProperty {
    public static final Identifier ID = Identifier.fromNamespaceAndPath("ic2", "upgrade_direction");
    public static final MapCodec<UpgradeDirection> CODEC = MapCodec.unit(new UpgradeDirection());

    @Override public MapCodec<UpgradeDirection> type() { return CODEC; }

    @Override public float get(ItemStack stack, ClientLevel level, ItemOwner owner, int seed) {
        if (!(stack.getItem() instanceof UpgradeItem)) return 0;
        int direction = Upgrades.direction(stack);
        return direction >= 1 && direction <= 6 ? direction : 0;
    }
}
