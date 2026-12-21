package ic2.port.dynamite;

import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

final class DynamiteItem extends Item implements ProjectileItem {
    private final boolean sticky;

    DynamiteItem(Properties properties, boolean sticky) {
        super(properties);
        this.sticky = sticky;
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        if (sticky) return InteractionResult.PASS;
        var level = context.getLevel();
        var face = context.getClickedFace();
        var pos = context.getClickedPos().relative(face);
        var player = context.getPlayer();
        if (player == null || !level.isInWorldBounds(pos) || !level.isLoaded(pos) || !level.isEmptyBlock(pos)
                || !level.mayInteract(player, pos) || !player.mayUseItemAt(pos, face, context.getItemInHand()))
            return InteractionResult.FAIL;
        var state = DynamiteContent.block.get().placement(level, pos, face);
        if (state == null) return InteractionResult.FAIL;
        if (!level.isClientSide()) {
            if (!level.setBlock(pos, state, Block.UPDATE_ALL)) return InteractionResult.FAIL;
            context.getItemInHand().consume(1, player);
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Projectile asProjectile(Level level, Position pos, ItemStack stack, Direction facing) {
        return new DynamiteProjectile(level, sticky, new Vec3(pos.x(), pos.y(), pos.z()), null, Dynamite.THROWN);
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level instanceof ServerLevel server) {
            double angle = Math.toRadians(player.getYRot());
            Vec3 start = player.getEyePosition().add(-Math.cos(angle) * .16, -.1, -Math.sin(angle) * .16);
            var shot = new DynamiteProjectile(level, sticky, start, player, Dynamite.THROWN);
            Vec3 aim = player.getLookAngle();
            shot.shoot(aim.x, aim.y, aim.z, 1, 1);
            if (!server.addFreshEntity(shot)) return InteractionResult.FAIL;
            player.getItemInHand(hand).consume(1, player);
            level.playSound(null, player.blockPosition(), SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS,
                    .5f, .4f / (level.getRandom().nextFloat() * .4f + .8f));
        }
        return InteractionResult.SUCCESS;
    }
}
