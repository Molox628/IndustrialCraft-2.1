package ic2.port.equipment;

import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.ItemAttributeModifiers;

/**
 * In Experimental, ItemArmorElectric and ItemArmorUtility inherit the diamond
 * material. Forge applies special absorption to players and then lets Minecraft
 * mitigate the remaining damage using the equipment attributes. Non-player
 * targets receive just the normal equipment pass.
 */
public final class ExperimentalArmor {
    private ExperimentalArmor() {}

    private static Identifier id(EquipmentSlot slot) {
        return EquipmentContent.id("experimental_armor." + slot.getName());
    }

    public static ItemAttributeModifiers modifiers(EquipmentSlot slot) {
        int points = switch (slot) {
            case FEET, HEAD -> 3;
            case LEGS -> 6;
            case CHEST -> 8;
            default -> throw new IllegalArgumentException("Not a suit slot: " + slot);
        };
        var group = EquipmentSlotGroup.bySlot(slot);
        return ItemAttributeModifiers.builder()
                .add(Attributes.ARMOR, new AttributeModifier(id(slot), points,
                        AttributeModifier.Operation.ADD_VALUE), group)
                .add(Attributes.ARMOR_TOUGHNESS, new AttributeModifier(id(slot), 2,
                        AttributeModifier.Operation.ADD_VALUE), group)
                .build();
    }

    /** Forge's HUD uses getArmorDisplay instead of the underlying diamond material.
     * Subtract only the bonuses actually installed, including during an equipment swap. */
    static int ordinaryPoints(Player player) {
        var armor = player.getAttribute(Attributes.ARMOR);
        int points = player.getArmorValue();
        if (armor != null) for (var slot : EquipmentSlotGroup.ARMOR) {
            var modifier = armor.getModifier(id(slot));
            if (modifier != null) points -= (int)modifier.amount();
        }
        return Math.max(points, 0);
    }
}
