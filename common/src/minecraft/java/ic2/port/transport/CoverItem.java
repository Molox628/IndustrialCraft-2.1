package ic2.port.transport;

import ic2.port.materials.WrenchItem;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

/** Item path for sneaking players. Normal clicks use Pipe.useItemOn with the same hit test. */
public final class CoverItem extends Item {
    public CoverItem(Properties properties) { super(properties); }

    @Override public InteractionResult useOn(UseOnContext context) {
        var player = context.getPlayer();
        var level = context.getLevel();
        var pos = context.getClickedPos();
        if (player == null || !level.isLoaded(pos) || !TransportContent.isPipe(context.getClickedBlockState()))
            return InteractionResult.PASS;
        var side = WrenchItem.selected(pos, context.getClickedFace(), context.getClickLocation());
        return side != null && level.getBlockEntity(pos) instanceof TransportEntity pipe
                && pipe.cover(player,side,context.getItemInHand(),context.getHand())
                ? InteractionResult.SUCCESS : InteractionResult.FAIL;
    }
}
