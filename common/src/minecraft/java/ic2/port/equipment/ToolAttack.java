package ic2.port.equipment;

import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;

/** Effective player damage and attack speed from the original main-hand modifiers. */
public enum ToolAttack {
    HAND_TOOL(3, 4), IRON(5, 1), DIAMOND(6, 1), CHAINSAW(10, 1), ACTIVE_SABER(21, 1);

    public final ItemAttributeModifiers modifiers;

    ToolAttack(int damage, int speed) {
        // A bare player already has one point of damage and four attacks per second.
        modifiers = ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID,
                        damage - 1, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID,
                        speed - 4, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .build();
    }

    /** Only the modifiers derived from this tool's current charge and mode are
     * intrinsic. A custom modifier patch must not make another item recyclable. */
    public static boolean hasStandardWeaponStats(ItemStack stack) {
        return stack.getItem() instanceof ElectricTool tool
                && (tool.gear == Gear.CHAINSAW || tool.gear == Gear.NANO_SABER)
                && tool.weaponStats(stack).equals(stack.get(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS));
    }

    /** Charge can cross a weapon threshold in a crafting grid or a battery slot outside the hotbar. */
    public static void chargeChanged(ItemStack stack) {
        if (stack.getItem() instanceof ElectricTool tool
                && (tool.gear == Gear.CHAINSAW || tool.gear == Gear.NANO_SABER))
            tool.updateWeapon(stack);
    }
}
