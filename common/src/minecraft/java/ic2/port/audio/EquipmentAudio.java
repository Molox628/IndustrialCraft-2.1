package ic2.port.audio;

import ic2.port.audio.MachineAudioClient.Channel;
import ic2.port.energy.EnergizedItem;
import ic2.port.equipment.Controls;
import ic2.port.equipment.JetpackAttachment;
import java.util.ArrayList;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Sounds attached to the local player's hand and backpack, sharing the machine source limit. */
final class EquipmentAudio {
    private final Channel idle = new Channel(), blade = new Channel(), start = new Channel();
    private final Channel spinDown = new Channel(), pack = new Channel();
    private final Channel[] channels = {idle, blade, start, spinDown, pack};
    private AudioPlan.Hand hand = AudioPlan.Hand.EMPTY;
    private boolean thrust;
    private float swing = -1;

    void reset(SoundManager manager) {
        for (Channel channel : channels) channel.set(manager, null, false);
        hand = AudioPlan.Hand.EMPTY;
        swing = -1;
        thrust = false;
    }

    void tick(LocalPlayer player, SoundManager manager, float volume, ArrayList<Channel> audible) {
        if (!player.isAlive() || player.isSpectator()) {
            reset(manager);
            return;
        }
        for (Channel channel : channels) channel.poll(manager);
        var held = player.getMainHandItem();
        var current = AudioPlan.Hand.select(key(held), held.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                .copyTag().getIntOr("ic2Mode", 0));
        if (current != hand) {
            if (hand == AudioPlan.Hand.SAW) spinDown.set(manager, "Tools/Chainsaw/ChainsawStop.ogg", false);
            if (current == AudioPlan.Hand.SABER) start.set(manager, "Tools/Nanosabre/NanosabrePowerup.ogg", false);
            idle.set(manager, current.loop, true);
            hand = current;
        }
        var action = player.getCurrentSwing();
        float next = player.isSwinging() && action != null && action.hand() == InteractionHand.MAIN_HAND
                ? player.getSwingAnimation(1) : -1;
        if (hand == AudioPlan.Hand.SABER && next >= 0 && (swing < 0 || next < swing)) {
            int sample = 1 + player.getRandom().nextInt(3);
            blade.set(manager, "Tools/Nanosabre/NanosabreSwing" + sample + ".ogg", false);
        }
        swing = next;

        boolean flying = powered(player);
        if (flying != thrust) pack.set(manager, flying ? "Tools/Jetpack/JetpackLoop.ogg" : null, true);
        thrust = flying;
        for (Channel channel : channels) channel.queue(volume, audible, manager);
    }

    private static String key(ItemStack stack) {
        return stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private static boolean powered(LocalPlayer player) {
        if (player.isPassenger() || player.getAbilities().flying) return false;
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (chest.isEmpty()) return false;
        var data = chest.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!Controls.jump(player) && (player.onGround() || !data.getBooleanOr("hoverMode", false))) return false;
        return switch (key(chest)) {
            case "ic2:jetpack" -> data.getIntOr("ic2Tank", 0) > 0;
            case "ic2:jetpack_electric", "ic2:quantum_chestplate" -> EnergizedItem.charge(chest) > 0;
            default -> JetpackAttachment.cell(chest) != null && EnergizedItem.charge(chest) > 0;
        };
    }
}
