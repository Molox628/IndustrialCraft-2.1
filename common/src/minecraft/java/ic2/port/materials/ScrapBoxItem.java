package ic2.port.materials;

import ic2.port.logic.ScrapBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

final class ScrapBoxItem extends Item {
    ScrapBoxItem(Properties properties) { super(properties); }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!level.isClientSide()) {
            var key = Identifier.parse(ScrapBox.draw(level.getRandom().nextInt(ScrapBox.TOTAL)));
            var item = BuiltInRegistries.ITEM.getOptional(key);
            if (item.isEmpty()) return InteractionResult.FAIL;
            player.getItemInHand(hand).consume(1, player);
            Block.popResource(level, player.blockPosition(), new ItemStack(item.get()));
        }
        return InteractionResult.SUCCESS;
    }
}
