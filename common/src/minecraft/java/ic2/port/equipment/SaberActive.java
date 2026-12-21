package ic2.port.equipment;

import com.mojang.serialization.MapCodec;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.conditional.ConditionalItemModelProperty;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Use the same switch as the weapon, even before an inventory tick updates its cached visual data. */
public record SaberActive() implements ConditionalItemModelProperty {
    public static final Identifier ID = Identifier.fromNamespaceAndPath("ic2", "saber_active");
    public static final MapCodec<SaberActive> CODEC = MapCodec.unit(new SaberActive());

    @Override public MapCodec<SaberActive> type() { return CODEC; }

    @Override public boolean get(ItemStack stack, ClientLevel level, LivingEntity owner,
                                 int seed, ItemDisplayContext display) {
        return stack.getItem() instanceof ChargedGear item && item.gear == Gear.NANO_SABER
                && ChargedGear.mode(stack) == 1;
    }
}
