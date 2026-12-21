package ic2.port.handheld;

import com.mojang.serialization.MapCodec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.conditional.ConditionalItemModelProperty;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** A local menu is sufficient. Never mark a stack or reveal the contents of somebody else's toolbox. */
public record ToolboxOpen() implements ConditionalItemModelProperty {
    public static final Identifier ID = Identifier.fromNamespaceAndPath("ic2", "toolbox_open");
    public static final MapCodec<ToolboxOpen> CODEC = MapCodec.unit(new ToolboxOpen());

    @Override public MapCodec<ToolboxOpen> type() { return CODEC; }

    @Override public boolean get(ItemStack stack, ClientLevel level, LivingEntity owner,
                                 int seed, ItemDisplayContext display) {
        var player = Minecraft.getInstance().player;
        if (player == null || owner != null && owner != player
                || !(player.containerMenu instanceof BoxMenu box) || box.rules != BoxRules.TOOLS
                || !box.stillValid(player)) return false;
        ItemStack current = player.getItemInHand(box.hand);
        if (current != player.getInventory().getItem(box.locked) || current.isEmpty()) return false;
        if (display == ItemDisplayContext.GUI) return stack == current;
        if (owner == null || !display.firstPerson() && display != ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                && display != ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) return false;
        // First-person rendering can retain an equal copy while the hand is being raised.
        boolean left = (player.getMainArm() == HumanoidArm.LEFT) == (box.hand == InteractionHand.MAIN_HAND);
        if (left != display.leftHand()) return false;
        if (stack == current) return true;
        if (stack == player.getItemInHand(box.hand == InteractionHand.MAIN_HAND
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND)) return false;
        for (var other : player.getInventory().getNonEquipmentItems()) if (other == stack) return false;
        return ItemStack.matches(stack, current);
    }
}
