package ic2.port.dynamite;

import ic2.port.audio.AudioContent;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

final class RemoteItem extends Item {
    private static final String LINK_DATA = "ic2DynamiteLinks";

    RemoteItem(Properties properties) { super(properties); }

    private static CompoundTag data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompoundOrEmpty(LINK_DATA);
    }
    private static String dimension(Level level) { return level.dimension().identifier().toString(); }
    private static RemoteLinks links(ItemStack stack, Level level) {
        return new RemoteLinks(data(stack).getLongArray(dimension(level)).orElseGet(() -> new long[0]));
    }
    private static void store(ItemStack stack, Level level, RemoteLinks links) {
        var data = data(stack);
        long[] entries = links.save();
        if (entries.length == 0) data.remove(dimension(level));
        else data.putLongArray(dimension(level), entries);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            if (data.isEmpty()) tag.remove(LINK_DATA);
            else tag.put(LINK_DATA, data);
        });
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        // Only a deliberate click in the air detonates. A block click can never fire the remote.
        if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        var pos = context.getClickedPos();
        var player = context.getPlayer();
        var stack = context.getItemInHand();
        if (!(level.getBlockEntity(pos) instanceof DynamiteBlock.Link charge)) return InteractionResult.SUCCESS;
        if (player == null || !level.mayInteract(player, pos) || !player.mayUseItemAt(pos, context.getClickedFace(), stack))
            return InteractionResult.FAIL;
        var state = charge.getBlockState();
        boolean linked = state.getValue(DynamiteBlock.LINKED);
        RemoteLinks links = links(stack, level);
        long token = 0;
        if (linked) {
            if (!links.unlink(pos.asLong(), charge.token)) {
                player.sendOverlayMessage(Component.translatable("ic2.remote.foreign"));
                return InteractionResult.SUCCESS;
            }
        } else {
            do token = level.getRandom().nextLong(); while (token == 0);
            links.link(pos.asLong(), token);
        }
        if (!level.setBlock(pos, state.setValue(DynamiteBlock.LINKED, !linked), Block.UPDATE_ALL))
            return InteractionResult.FAIL;
        charge.token = token;
        charge.setChanged();
        store(stack, level, links);
        return InteractionResult.SUCCESS;
    }

    @Override public InteractionResult use(Level world, Player player, InteractionHand hand) {
        if (world instanceof ServerLevel level) {
            var stack = player.getItemInHand(hand);
            RemoteLinks links = links(stack, level);
            links.resolve((position, token) -> {
                var pos = BlockPos.of(position);
                if (!level.isLoaded(pos) || !level.mayInteract(player, pos)) return false;
                if (!(level.getBlockEntity(pos) instanceof DynamiteBlock.Link charge)
                        || charge.token != token || !charge.getBlockState().getValue(DynamiteBlock.LINKED))
                    return true;
                if (!player.mayUseItemAt(pos, charge.getBlockState().getValue(DynamiteBlock.FACING), stack)) return false;
                return DynamiteBlock.prime(level, pos, player);
            });
            store(stack, level, links);
            AudioContent.play(level, player.blockPosition(), "Tools/dynamiteomote.ogg");
        }
        return InteractionResult.SUCCESS;
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                         Consumer<Component> tooltip, TooltipFlag flag) {
        var data = data(stack);
        int count = 0;
        for (String key : data.keySet()) count += data.getLongArray(key).map(a -> a.length / 2).orElse(0);
        if (count > 0) tooltip.accept(Component.translatable("ic2.remote.linked", count));
    }
}
