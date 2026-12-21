package ic2.port.rotors;

import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;

/** ItemBarrel occupies an existing plain wood frame. It is not a freestanding block item. */
final class BarrelItem extends BlockItem {
    private static final String KEY="ic2Brew";
    BarrelItem(Block block, Properties settings) { super(block,settings); }

    static Block scaffold() {
        return BuiltInRegistries.BLOCK.getOptional(Identifier.parse("ic2:wood_scaffold")).orElseThrow();
    }

    static ItemStack packed(Barrel barrel) {
        var item=new ItemStack(WorldContent.barrel.get());
        int value=barrel.pack();
        if (value!=0) CustomData.update(DataComponents.CUSTOM_DATA,item,data->data.putInt(KEY,value));
        return item;
    }

    static Barrel contents(ItemStack held) {
        var tag=held.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        return Barrel.unpack(tag.getIntOr(KEY,tag.contains(KEY) ? -1 : 0));
    }

    @Override public Component getName(ItemStack stack) {
        var b=contents(stack);
        return b==null || b.amount==0 ? Component.translatable("brew.ic2.empty")
                : Component.translatable("brew.ic2.litres",b.amount);
    }

    @Override public InteractionResult place(BlockPlaceContext context) { return InteractionResult.PASS; }

    @Override public InteractionResult useOn(UseOnContext context) {
        var level=context.getLevel();
        var pos=context.getClickedPos();
        var player=context.getPlayer();
        var side=context.getClickedFace();
        var held=context.getItemInHand();
        if (player==null || !level.isLoaded(pos) || !level.getBlockState(pos).is(scaffold()))
            return InteractionResult.PASS;
        if (held.isEmpty() || !held.is(this) || player.getItemInHand(context.getHand())!=held
                || !Brewing.permitted(player,pos,context.getHand(),side)) return InteractionResult.FAIL;
        var saved=contents(held);
        if (saved==null) return InteractionResult.FAIL;
        Direction facing=side.getAxis().isHorizontal() ? side : context.getHorizontalDirection().getOpposite();
        var state=getBlock().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,facing);
        if (!level.isUnobstructed(state,pos,CollisionContext.empty())) return InteractionResult.FAIL;
        if (!level.isClientSide()) {
            if (!level.setBlockAndUpdate(pos,state) || !(level.getBlockEntity(pos) instanceof WorldMachine tile)
                    || tile.brewing==null) return InteractionResult.FAIL;
            tile.brewing.install(saved);
            held.consume(1,player);
        }
        return InteractionResult.SUCCESS;
    }
}
