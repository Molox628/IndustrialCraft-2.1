package ic2.port.mining;

import ic2.api.event.LaserEvent.LaserHitsBlockEvent;
import ic2.port.devices.DeviceEntity;
import ic2.port.explosion.Explosions;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.shapes.CollisionContext;

final class LaserImpact {
    enum Result { FAILED, BROKEN, SMELTED }
    private static final Identifier GLASS = Identifier.fromNamespaceAndPath("ic2", "reinforced_glass");
    private static final Identifier ITNT = Identifier.fromNamespaceAndPath("ic2", "itnt");
    private static final Identifier NUKE = Identifier.fromNamespaceAndPath("ic2", "nuke");

    static boolean transparent(BlockState state) {
        return state.isAir() || state.is(Blocks.GLASS) || state.is(Blocks.GLASS_PANE)
                || GLASS.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
    }

    private static boolean accessible(ServerLevel level, ServerPlayer player, BlockPos pos,
                                      BlockState state, BlockEntity tile) {
        return player.level() == level && !player.isRemoved() && !player.isSpectator() && player.mayBuild()
                && level.isLoaded(pos) && player.mayInteract(level, pos) && level.mayInteract(player, pos)
                && !player.blockActionRestricted(level, pos, player.gameMode.getGameModeForPlayer())
                && (!(state.getBlock() instanceof GameMasterBlock) || player.canUseGameMasterBlocks())
                && level.getBlockState(pos) == state && level.getBlockEntity(pos) == tile
                && (!(tile instanceof DeviceEntity device) || device.permits(player))
                && (!(tile instanceof BaseContainerBlockEntity container) || container.canOpen(player));
    }

    static boolean permitted(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state, BlockEntity tile) {
        return accessible(level, player, pos, state, tile)
                && MiningContent.protection.allow(level, player, pos, state, tile)
                && accessible(level, player, pos, state, tile);
    }

    static Result breakBlock(ServerLevel level, ServerPlayer shooter, LivingEntity owner, LaserProjectile beam,
                             BlockState state, BlockEntity tile, LaserHitsBlockEvent event) {
        var pos = event.pos;
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (state.getBlock() instanceof TntBlock || ITNT.equals(id) || NUKE.equals(id)) {
            Explosions.hit(level, pos, beam, owner);
            return Result.BROKEN;
        }

        boolean wood = state.is(BlockTags.LOGS) || state.is(BlockTags.PLANKS)
                || state.getSounds().filter(BlockSoundSets.WOOD::equals).isPresent();
        List<ItemStack> drops = !event.dropBlock || event.smelt && wood ? List.of()
                : Block.getDrops(state, level, pos, tile, shooter, new ItemStack(Items.DIAMOND_PICKAXE));
        var products = new ArrayList<ItemStack>();
        if (event.smelt) for (var drop : drops) {
            var input = new SingleRecipeInput(drop);
            var recipe = level.recipeAccess().getRecipeFor(RecipeType.SMELTING, input, level);
            if (recipe.isEmpty()) continue;
            var result = recipe.get().value().assemble(input);
            if (!result.isEmpty()) products.add(result);
        }

        // Loot functions and event callbacks can replace the target. Commit once, before emitting any items.
        if (beam.isRemoved() || !accessible(level, shooter, pos, state, tile) || !level.removeBlock(pos, false))
            return Result.FAILED;
        level.gameEvent(shooter, GameEvent.BLOCK_DESTROY, pos);
        MiningContent.protection.after(level, shooter, pos, state, tile);
        if (products.isEmpty()) {
            for (var drop : drops) {
                if (level.getRandom().nextFloat() < event.dropChance) Block.popResource(level, pos, drop);
            }
        } else {
            for (var product : products) {
                if (!place(level, pos, product)) Block.popResource(level, pos, product);
            }
        }
        if (state.ignitedByLava() && level.getRandom().nextInt(10) == 0 && level.isEmptyBlock(pos)) {
            var fire = BaseFireBlock.getState(level, pos);
            if (fire.canSurvive(level, pos)) level.setBlockAndUpdate(pos, fire);
        }
        return products.isEmpty() ? Result.BROKEN : Result.SMELTED;
    }

    private static boolean place(ServerLevel level, BlockPos pos, ItemStack product) {
        if (!(product.getItem() instanceof BlockItem item) || !level.isEmptyBlock(pos)) return false;
        var state = Block.updateFromNeighbourShapes(item.getBlock().defaultBlockState(), level, pos);
        if (state.isAir() || !state.canSurvive(level, pos)
                || !level.isUnobstructed(state, pos, CollisionContext.empty()) || !level.setBlockAndUpdate(pos, state))
            return false;
        if (product.getCount() > 1) Block.popResource(level, pos, product.copyWithCount(product.getCount() - 1));
        return true;
    }

    private LaserImpact() {}
}
