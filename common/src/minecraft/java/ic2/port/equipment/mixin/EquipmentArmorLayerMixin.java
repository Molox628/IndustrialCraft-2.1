package ic2.port.equipment.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import ic2.port.equipment.JetpackAttachment;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** LayerJetpackOverride for the extraction renderer. Never replace the actual chest item. */
@Mixin(HumanoidArmorLayer.class)
abstract class EquipmentArmorLayerMixin {
    @Unique private static final ResourceKey<EquipmentAsset> IC2_PACK =
            ResourceKey.create(EquipmentAssets.ROOT_ID, Identifier.fromNamespaceAndPath("ic2", "jetpack"));
    @Shadow @Final private EquipmentLayerRenderer equipmentRenderer;
    @Shadow private HumanoidModel<HumanoidRenderState> getArmorModel(HumanoidRenderState state, EquipmentSlot slot) {
        throw new AssertionError();
    }

    // Vanilla otherwise removes chest equipment with no model from the extracted render state.
    @Inject(method = "shouldRender(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/EquipmentSlot;)Z",
            at = @At("RETURN"), cancellable = true)
    private static void ic2$keepAttachment(ItemStack stack, EquipmentSlot slot, CallbackInfoReturnable<Boolean> result) {
        if (slot == EquipmentSlot.CHEST && !result.getReturnValueZ() && JetpackAttachment.cell(stack) != null)
            result.setReturnValue(true);
    }

    @Inject(method = "renderArmorPiece", at = @At("RETURN"))
    private void ic2$renderAttachment(PoseStack poses, SubmitNodeCollector collector, ItemStack stack,
            EquipmentSlot slot, int light, HumanoidRenderState state, CallbackInfo callback) {
        if (slot != EquipmentSlot.CHEST || JetpackAttachment.cell(stack) == null) return;
        // A separate pass after the chest and its trim, with no inherited dye, trim or glint.
        equipmentRenderer.renderLayers(EquipmentClientInfo.LayerType.HUMANOID, IC2_PACK,
                getArmorModel(state, slot), state, ItemStack.EMPTY, poses, collector,
                light, null, state.outlineColor, 8);
    }
}
