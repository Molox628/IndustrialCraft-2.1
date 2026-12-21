package ic2.port.equipment;

import ic2.port.RubberContent;
import ic2.port.handheld.HandheldContent;
import net.minecraft.server.level.ServerPlayer;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import static ic2.port.energy.EnergizedItem.charge;
import static ic2.port.energy.EnergizedItem.consume;

class ElectricTool extends ChargedGear {
    ElectricTool(Properties properties, Gear gear) { super(properties, gear); }

    private boolean ready(ItemStack stack) {
        return charge(stack) >= gear.cost && (gear != Gear.NANO_SABER || mode(stack) == 1);
    }

    private boolean effective(BlockState state) {
        return switch (gear) {
            case DRILL, DIAMOND_DRILL, IRIDIUM_DRILL ->
                    state.is(BlockTags.MINEABLE_WITH_PICKAXE) || state.is(BlockTags.MINEABLE_WITH_SHOVEL);
            case CHAINSAW -> state.is(BlockTags.MINEABLE_WITH_AXE) || state.is(ChainsawShearing.SHEARABLE)
                    || state.is(BlockTags.WOOL) || state.is(BlockTags.SWORD_EFFICIENT) || state.is(Blocks.COBWEB);
            case ELECTRIC_HOE -> state.is(BlockTags.MINEABLE_WITH_HOE);
            case NANO_SABER -> state.is(Blocks.COBWEB);
            default -> false;
        };
    }

    @Override public float getDestroySpeed(ItemStack stack, BlockState state) {
        if (gear == Gear.NANO_SABER) return mode(stack) == 1 ? state.is(Blocks.COBWEB) ? 50 : gear.speed : 1;
        if (!ready(stack)) return 1;
        return effective(state) ? gear.speed : 1;
    }
    @Override public boolean isCorrectToolForDrops(ItemStack stack, BlockState state) {
        if (!ready(stack) || !effective(state)) return false;
        return !state.is(switch (gear) {
            case IRIDIUM_DRILL -> BlockTags.INCORRECT_FOR_NETHERITE_TOOL;
            case DIAMOND_DRILL -> BlockTags.INCORRECT_FOR_DIAMOND_TOOL;
            default -> BlockTags.INCORRECT_FOR_IRON_TOOL;
        });
    }
    @Override public boolean canDestroyBlock(ItemStack stack, BlockState state, Level level, BlockPos pos, LivingEntity owner) {
        if (gear == Gear.NANO_SABER && owner instanceof Player player && player.isCreative()) return false;
        return super.canDestroyBlock(stack, state, level, pos, owner);
    }

    @Override public boolean mineBlock(ItemStack stack, Level level, BlockState state, BlockPos pos, LivingEntity miner) {
        if (gear == Gear.NANO_SABER) {
            if (mode(stack) != 1) return false;
            if (!level.isClientSide()) {
                drainSaber(stack, 80, miner);
                updateWeapon(stack);
            }
            return true;
        }
        if (gear.speed <= 0
                || (state.getDestroySpeed(level, pos) == 0 && !ChainsawShearing.enabled(stack, state))) return false;
        if (level.isClientSide()) return true;
        if (!useCharge(stack, gear.cost, miner)) return false;
        if ((gear == Gear.DRILL || gear == Gear.DIAMOND_DRILL || gear == Gear.IRIDIUM_DRILL)
                && miner instanceof Player player && !player.isCreative())
            ic2.port.audio.AudioContent.drill(level, pos, state.getDestroySpeed(level, pos));
        return true;
    }

    private boolean drainSaber(ItemStack stack, int amount, LivingEntity owner) {
        if (!useCharge(stack, amount, owner)) {
            mode(stack, 0);
            return false;
        }
        return true;
    }

    private static final EquipmentSlot[] ARMOR = {
            EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD
    };

    private void hitArmor(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (target instanceof Player victim && (victim.isCreative() || victim.isSpectator()
                || attacker instanceof ServerPlayer player && !player.canHarmPlayer(victim))) return;
        for (var slot : ARMOR) {
            if (charge(stack) < 2000) break;
            var piece = target.getItemBySlot(slot);
            if (!(piece.getItem() instanceof Wearables armor) || !armor.gear.suit() || piece.getCount() != 1) continue;
            if (!drainSaber(stack, 2000, attacker)) break;
            int drain = armor.gear.saberDrain(charge(piece));
            if (drain > 0) consume(piece, drain);
            if (charge(piece) == 0) target.setItemSlot(slot, ItemStack.EMPTY);
        }
    }

    @Override public void hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (attacker.level().isClientSide()) return;
        if (gear == Gear.CHAINSAW) {
            useCharge(stack, gear.cost, attacker);
        } else if (gear == Gear.NANO_SABER && mode(stack) == 1) {
            if (drainSaber(stack, gear.cost, attacker)) hitArmor(stack, target, attacker);
        } else return;
        updateWeapon(stack);
    }

    ItemAttributeModifiers weaponStats(ItemStack stack) {
        return gear == Gear.CHAINSAW
                ? (ready(stack) ? ToolAttack.CHAINSAW.modifiers : ItemAttributeModifiers.EMPTY)
                : (ready(stack) ? ToolAttack.ACTIVE_SABER.modifiers : ToolAttack.IRON.modifiers);
    }

    void updateWeapon(ItemStack stack) {
        if (gear == Gear.NANO_SABER) {
            boolean active = mode(stack) == 1;
            var model = stack.getOrDefault(DataComponents.CUSTOM_MODEL_DATA, CustomModelData.EMPTY);
            if (Boolean.TRUE.equals(model.getBoolean(0)) != active)
                stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(model.floats(), List.of(active),
                        model.strings(), model.colors()));
        }
        var attributes = weaponStats(stack);
        if (!attributes.equals(stack.get(DataComponents.ATTRIBUTE_MODIFIERS)))
            stack.set(DataComponents.ATTRIBUTE_MODIFIERS, attributes);
    }
    @Override public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity entity, InteractionHand hand) {
        if (gear != Gear.CHAINSAW || mode(stack) != 0 || !ready(stack) || !(entity instanceof Shearable sheep)
                || !sheep.readyForShearing()) return InteractionResult.PASS;
        if (entity.level() instanceof ServerLevel server && useCharge(stack, gear.cost, player))
            sheep.shear(server, SoundSource.PLAYERS, stack);
        return InteractionResult.SUCCESS;
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() == null) return InteractionResult.PASS;
        ItemStack stack = context.getItemInHand();
        if (gear == Gear.MINING_LASER && !Controls.mode(context.getPlayer()))
            return MiningLaser.onBlock(context);
        if (!context.getLevel().isClientSide() && (gear == Gear.DRILL || gear == Gear.DIAMOND_DRILL
                || gear == Gear.IRIDIUM_DRILL && !Controls.mode(context.getPlayer())
                || gear == Gear.CHAINSAW || gear == Gear.NANO_SABER))
            useCharge(stack, 0, context.getPlayer());
        if (!ready(stack)) return InteractionResult.PASS;
        if (gear == Gear.ELECTRIC_TREETAP) return RubberContent.tap(context, () -> useCharge(stack, gear.cost, context.getPlayer()));
        if (gear != Gear.ELECTRIC_HOE || context.getClickedFace() == Direction.DOWN) return InteractionResult.PASS;
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        var state = context.getClickedBlockState();
        boolean rooted = state.is(Blocks.ROOTED_DIRT);
        boolean coarse = state.is(Blocks.COARSE_DIRT);
        if (!rooted && (!level.isEmptyBlock(pos.above()) || !(coarse || state.is(Blocks.DIRT)
                || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.MYCELIUM) || state.is(Blocks.DIRT_PATH)))) return InteractionResult.PASS;
        var tilled = rooted || coarse ? Blocks.DIRT : Blocks.FARMLAND;
        if (!level.isClientSide() && level.setBlockAndUpdate(pos, tilled.defaultBlockState())) {
            useCharge(stack, gear.cost, context.getPlayer());
            if (rooted) Block.popResource(level, pos.above(), new ItemStack(Items.HANGING_ROOTS));
            level.playSound(null, pos, SoundEvents.HOE_TILL, SoundSource.BLOCKS, 1, 1);
        }
        return InteractionResult.SUCCESS;
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (gear == Gear.MINING_LASER) return MiningLaser.use(player, stack);
        if (gear == Gear.NANO_SABER) {
            if (mode(stack) != 1 && charge(stack) < 16) {
                if (!level.isClientSide() && !player.isSpectator()) useCharge(stack, 0, player);
                return InteractionResult.PASS;
            }
            if (!level.isClientSide()) {
                mode(stack, mode(stack) == 1 ? 0 : 1);
                updateWeapon(stack);
            }
            return InteractionResult.SUCCESS;
        }
        if (!level.isClientSide() && !player.isSpectator() && switch (gear) {
            case DRILL, DIAMOND_DRILL, IRIDIUM_DRILL, CHAINSAW, ELECTRIC_HOE, ELECTRIC_TREETAP -> true;
            default -> false;
        }) useCharge(stack, 0, player);
        if (gear == Gear.CHAINSAW && Controls.mode(player)) {
            if (!level.isClientSide()) {
                mode(stack, mode(stack) == 1 ? 0 : 1);
                player.sendOverlayMessage(Component.translatable(mode(stack) == 1 ? "ic2.hud.shear.off" : "ic2.hud.shear.on"));
            }
            return InteractionResult.SUCCESS;
        }
        if (gear == Gear.IRIDIUM_DRILL && Controls.mode(player)) {
            if (level instanceof ServerLevel server) {
                mode(stack, mode(stack) == 1 ? 0 : 1);
                enchant(server, stack);
                player.sendOverlayMessage(Component.translatable(mode(stack) == 1 ?
                        "enchantment.minecraft.silk_touch" : "enchantment.minecraft.fortune"));
            }
            return InteractionResult.SUCCESS;
        }
        if (gear.scannerRadius() > 0) {
            if (player.isSpectator() || stack.getCount() != 1) return InteractionResult.FAIL;
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            // Like ItemScanner, ask the electric item manager first. An empty scanner may
            // draw its very first scan from a compatible battery pack in the chest slot.
            if (!(player instanceof ServerPlayer server) || !useCharge(stack, gear.cost, player))
                return InteractionResult.FAIL;
            HandheldContent.scan(server, hand, gear.scannerRadius());
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    private static void enchant(ServerLevel server, ItemStack stack) {
        var enchantments = server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        var silk = enchantments.getOrThrow(Enchantments.SILK_TOUCH);
        var fortune = enchantments.getOrThrow(Enchantments.FORTUNE);
        boolean toggle = mode(stack) == 1;
        var current = stack.getEnchantments();
        if (current.getLevel(silk) == (toggle ? 1 : 0) && current.getLevel(fortune) == 3) return;
        var updated = new ItemEnchantments.Mutable(current);
        updated.set(silk, toggle ? 1 : 0);
        updated.set(fortune, 3);
        stack.set(DataComponents.ENCHANTMENTS, updated.toImmutable());
    }

    @Override public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, EquipmentSlot slot) {
        if (gear == Gear.IRIDIUM_DRILL) enchant(level, stack);
        if (gear == Gear.NANO_SABER && mode(stack) == 1 && owner instanceof Player player) {
            boolean hotbar = false;
            for (int i = 0; i < 9 && !hotbar; i++) hotbar = player.getInventory().getItem(i) == stack;
            if (level.getGameTime() % (hotbar ? 16 : 64) == 0) drainSaber(stack, hotbar ? 64 : 16, player);
        }
        if (gear == Gear.CHAINSAW || gear == Gear.NANO_SABER) updateWeapon(stack);
    }
}
