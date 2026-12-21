package ic2.port.energy;

import ic2.port.materials.ConstructionWall;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** A loaded roller. The plain item is recovered on the last use unless it can refill. */
final class PainterItem extends Item {
    private static final String REFILL = "autoRefill";
    private final Paint color;
    private final DyeColor dye;
    private final TagKey<Item> refills;
    private final Identifier sample;

    PainterItem(Properties properties, Paint color) {
        super(properties.durability(Paint.USES));
        this.color = color;
        dye = DyeColor.valueOf(color.name());
        // Use the recipe's complete dye group, including the pre-flattening materials and addon tags.
        refills = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("ic2","recipe_ore/dye_"+color.id()));
        sample = Identifier.withDefaultNamespace(switch (color) {
            case BLACK -> "ink_sac";
            case BLUE -> "lapis_lazuli";
            case BROWN -> "cocoa_beans";
            case WHITE -> "bone_meal";
            default -> color.id()+"_dye";
        });
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();
        if (player == null || !level.mayInteract(player, pos)
                || !player.mayUseItemAt(pos, context.getClickedFace(), context.getItemInHand()))
            return InteractionResult.PASS;
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof WireBlock && level.getBlockEntity(pos) instanceof WireEntity wire && wire.isFoamed()) {
            if (!wire.paintFoam(dye)) return InteractionResult.PASS;
            if (!level.isClientSide()) finish(level, pos, player, context.getHand());
            return InteractionResult.SUCCESS;
        }
        BlockState next = state.getBlock() instanceof WireBlock wire
                ? wire.painted(level, pos, state, color) : state.getBlock() instanceof ConstructionWall ? ConstructionWall.paint(state, dye) : vanilla(state);
        if (next == state) return InteractionResult.PASS;
        if (!level.isClientSide()) {
            if (!level.setBlock(pos, next, Block.UPDATE_ALL)) return InteractionResult.FAIL;
            finish(level, pos, player, context.getHand());
        }
        return InteractionResult.SUCCESS;
    }

    // In 1.12 these blocks shared a colour property. Preserve all other state,
    // notably waterlogging and pane connections, when changing modern block IDs.
    private BlockState vanilla(BlockState state) {
        if (state.hasBlockEntity()) return state;
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (!id.getNamespace().equals("minecraft")) return state;
        String path = id.getPath();
        for (DyeColor old : DyeColor.VALUES) {
            String prefix = old.getName() + "_";
            if (path.startsWith(prefix)) {
                path = path.substring(prefix.length());
                break;
            }
        }
        String family = switch (path) {
            case "glass", "glass_pane" -> "stained_" + path;
            case "stained_glass", "stained_glass_pane", "terracotta", "wool", "carpet",
                 "concrete", "concrete_powder" -> path;
            default -> null;
        };
        if (family == null) return state;
        var target = Identifier.withDefaultNamespace(color.id() + "_" + family);
        return BuiltInRegistries.BLOCK.getOptional(target).map(block -> block.withPropertiesOf(state)).orElse(state);
    }

    @Override public InteractionResult interactLivingEntity(ItemStack stack, Player player,
                                                            LivingEntity entity, InteractionHand hand) {
        if (!(entity instanceof Sheep sheep) || !sheep.isAlive() || sheep.getColor() == dye)
            return InteractionResult.PASS;
        if (!sheep.level().isClientSide()) {
            sheep.setColor(dye);
            finish(sheep.level(), sheep.blockPosition(), player, hand);
        }
        return InteractionResult.SUCCESS;
    }

    void paintPlacedCable(Level level, BlockPos pos, Player player, WireBlock wire, BlockState state) {
        if (!wire.cable(state).paintable()) return;
        var next = wire.painted(level,pos,state,color);
        if (next != state && !level.setBlock(pos,next,Block.UPDATE_ALL)) return;
        finish(level,pos,player,InteractionHand.OFF_HAND);
    }

    private void finish(Level level, BlockPos pos, Player player, InteractionHand hand) {
        ic2.port.audio.AudioContent.play(level, pos, "Tools/Painter.ogg");
        if (player.hasInfiniteMaterials()) return;
        ItemStack stack = player.getItemInHand(hand);
        int damage = Paint.afterUse(stack.getDamageValue(), refill(stack), () -> consumeDye(player));
        if (damage < 0) {
            ItemStack empty = stack.transmuteCopy(EnergyContent.painter.get());
            empty.remove(DataComponents.DAMAGE);
            player.setItemInHand(hand, empty);
        } else stack.setDamageValue(damage);
        player.getInventory().setChanged();
    }

    private boolean consumeDye(Player player) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack candidate = inventory.getItem(i);
            if (candidate.isEmpty() || candidate.getItem()==this || !candidate.is(refills)) continue;
            return !inventory.removeItem(i, 1).isEmpty();
        }
        return false;
    }

    private static boolean refill(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getBooleanOr(REFILL, false);
    }

    private static Component mode(boolean enabled) {
        return Component.translatable(enabled ? "ic2.painter.refill.on" : "ic2.painter.refill.off");
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!ic2.port.equipment.Controls.mode(player)) return InteractionResult.PASS;
        if (!level.isClientSide()) {
            ItemStack stack = player.getItemInHand(hand);
            boolean enabled = !refill(stack);
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putBoolean(REFILL, enabled));
            player.sendOverlayMessage(mode(enabled));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                         Consumer<Component> tooltip, TooltipFlag flag) {
        BuiltInRegistries.ITEM.getOptional(sample).ifPresent(item -> tooltip.accept(item.getDefaultInstance().getHoverName()));
        if (!flag.isAdvanced()) return;
        tooltip.accept(Component.translatable("ic2.painter.left", Paint.USES - stack.getDamageValue(), Paint.USES));
        if (color == Paint.BLACK) tooltip.accept(Component.translatable("ic2.painter.neutral"));
        tooltip.accept(mode(refill(stack)));
        tooltip.accept(Component.translatable("ic2.painter.controls"));
    }
}
