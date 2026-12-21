package ic2.port.energy;

import com.mojang.serialization.MapCodec;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemStack;

/** Render the actual EU, including stacks from old worlds with missing or stale model data. */
public record BatteryStage() implements RangeSelectItemModelProperty {
    public static final Identifier ID = Identifier.fromNamespaceAndPath("ic2", "battery_stage");
    public static final MapCodec<BatteryStage> CODEC = MapCodec.unit(new BatteryStage());

    @Override public MapCodec<BatteryStage> type() { return CODEC; }

    @Override public float get(ItemStack stack, ClientLevel level, ItemOwner owner, int seed) {
        return stack.getItem() instanceof EnergizedItem battery ? battery.stage(stack) : 0;
    }
}
