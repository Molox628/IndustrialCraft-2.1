package ic2.port.materials;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

final class FluidPack extends Item {
    private final boolean jet;
    private final int capacity;
    FluidPack(Properties p,boolean jet) {
        super(p.stacksTo(1).component(DataComponents.UNBREAKABLE,net.minecraft.util.Unit.INSTANCE));
        this.jet=jet;
        capacity=jet?30000:80000;
    }
    private int amount(ItemStack pack) {
        return Math.clamp(pack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getIntOr("ic2Tank",0),0,capacity);
    }
    private static void store(ItemStack pack,int amount) {
        CustomData.update(DataComponents.CUSTOM_DATA,pack,tag->tag.putInt("ic2Tank",amount));
    }
    @Override public boolean isBarVisible(ItemStack stack) { return true; }
    @Override public int getBarWidth(ItemStack stack) { return Math.round(13f*amount(stack)/capacity); }
    @Override public int getBarColor(ItemStack stack) { return net.minecraft.util.Mth.hsvToRgb(amount(stack)/(3f*capacity),1f,1f); }

    @Override public InteractionResult use(Level level,Player player,InteractionHand hand) {
        if (!player.isShiftKeyDown()) return super.use(level,player,hand);
        var pack=player.getItemInHand(hand);
        var cell=player.getItemInHand(hand==InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND);
        var id=BuiltInRegistries.ITEM.getKey(cell.getItem());
        if (!id.equals(Progression.id(jet?"biogas_cell":"cf_cell")) || amount(pack)>capacity-1000) return InteractionResult.PASS;
        if (!level.isClientSide()) {
            store(pack,amount(pack)+1000);
            if (!player.isCreative()) {
                cell.shrink(1);
                var empty=new ItemStack(BuiltInRegistries.ITEM.getOptional(Progression.id("fluid_cell")).orElseThrow());
                if (!player.addItem(empty)) net.minecraft.world.level.block.Block.popResource(level,player.blockPosition(),empty);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override public void inventoryTick(ItemStack pack,ServerLevel level,Entity entity,EquipmentSlot slot) {
        if (!jet || slot!=EquipmentSlot.CHEST || !(entity instanceof ServerPlayer player)) return;
        int fuel=amount(pack);
        int cost=ic2.port.equipment.JetpackAttachment.fuelTick(player,pack,fuel,capacity);
        if (cost>0) store(pack,fuel-cost);
    }
}
