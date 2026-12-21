package ic2.port.fluids;

import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.InteractionEvent;
import ic2.api.transport.FluidPort;
import ic2.port.devices.DeviceEntity;
import net.minecraft.core.component.DataComponentPatch;
import java.util.WeakHashMap;
import ic2.port.transport.TransportContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import java.util.function.Predicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.HitResult;

/** Tank transfers use integral mB. Only a full, plain cell can place a fluid block. */
public final class WorldCells {
    private static final String EMPTY = "ic2:fluid_cell";

    static void register() {
        InteractionEvent.RIGHT_CLICK_BLOCK.register(WorldCells::usePort);
        InteractionEvent.RIGHT_CLICK_ITEM.register(WorldCells::useWorld);
    }

    static String key(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }
    public static boolean isCell(ItemStack stack) {
        if (stack.isEmpty()) return false;
        return NativeCells.resolve().read(stack) != null;
    }

    private record Click(net.minecraft.resources.ResourceKey<Level> level, BlockPos pos, long time, ItemStack result) {}
    private static final WeakHashMap<Player, Click> LAST = new WeakHashMap<>();

    static boolean mayUse(Player player, BlockPos pos, Direction face, ItemStack stack) {
        var level = player.level();
        return player.isAlive() && !player.isSpectator() && face != null && level.isLoaded(pos)
                && player.isWithinBlockInteractionRange(pos, 1) && level.mayInteract(player, pos)
                && player.mayUseItemAt(pos, face, stack);
    }

    static void exchange(Player player, InteractionHand hand, ItemStack replacement) {
        if (player.isCreative() && key(replacement).equals(EMPTY)) return;
        player.setItemInHand(hand, ItemUtils.createFilledResult(player.getItemInHand(hand), player, replacement));
    }

    private static EventResult usePort(Player player, InteractionHand hand, BlockPos pos, Direction side) {
        var stack = player.getItemInHand(hand);
        if (!isCell(stack) || !mayUse(player, pos, side, stack)) return EventResult.pass();
        Level level = player.level();
        var target = level.getBlockEntity(pos);
        if (!(target instanceof FluidPort port)) return ExternalCells.use(player, hand, pos, side, target);
        if (!TransportContent.open(port, side) || port instanceof DeviceEntity device && !device.permits(player))
            return EventResult.interruptFalse();
        // Block entity contents are authoritative only on the server.
        if (level.isClientSide()) return EventResult.interruptTrue();
        if (port instanceof BaseContainerBlockEntity inventory && !inventory.canOpen(player))
            return EventResult.interruptFalse();
        var last = LAST.get(player);
        if (last != null && last.time == level.getGameTime() && last.level == level.dimension()
                && pos.equals(last.pos) && (last.result == null || last.result == stack))
            return EventResult.interruptFalse();
        var cells = NativeCells.resolve();
        var state = cells.read(stack);
        if (state == null || !state.patch().isEmpty()) return EventResult.interruptFalse();
        String stored = port.fluidId();
        String fluid = state.amount() > 0 ? BuiltInRegistries.FLUID.getKey(state.fluid()).toString() : stored;
        if (fluid == null || fluid.isEmpty()) return EventResult.pass();
        var id = Identifier.tryParse(fluid);
        var type = id == null ? null : BuiltInRegistries.FLUID.getOptional(id).orElse(null);
        if (type == null || type == Fluids.EMPTY) return EventResult.interruptFalse();
        boolean fill = state.amount() == 0 || state.amount() < 1000 && !player.isShiftKeyDown() && fluid.equals(stored);
        if (fill && !TransportContent.canDrain(port,side)) return EventResult.interruptFalse();
        int limit = fill ? 1000 - state.amount() : state.amount();
        int count = fill || player.hasInfiniteMaterials() ? 1 : stack.getCount();
        int completed = 0;
        LAST.put(player,new Click(level.dimension(),pos.immutable(),level.getGameTime(),null));
        try {
            for (int i = 0; i < count; i++) {
                if (stack.isEmpty() || player.getItemInHand(hand) != stack) break;
                var before = stack.copy();
                long amount = fill ? port.drain(fluid,limit,true) : port.fill(fluid,limit,true);
                if (amount < 1 || amount > limit) break;
                int next = state.amount() + (int)(fill ? amount : -amount);
                var result = cells.write(stack,type,DataComponentPatch.EMPTY,next);
                if (result.isEmpty() || level != player.level() || !mayUse(player,pos,side,stack)
                        || target.isRemoved() || level.getBlockEntity(pos) != target
                        || !TransportContent.open(port,side) || fill && !TransportContent.canDrain(port,side)
                        || port instanceof DeviceEntity owner && !owner.permits(player)
                        || target instanceof BaseContainerBlockEntity container && !container.canOpen(player)
                        || player.getItemInHand(hand) != stack || !ItemStack.matches(stack,before)
                        || !ExternalCells.room(player,stack,result)) break;
                long moved = fill ? port.drain(fluid,amount,false) : port.fill(fluid,amount,false);
                if (moved <= 0 || moved > amount) break;
                if (moved != amount)
                    result = cells.write(stack,type,DataComponentPatch.EMPTY,state.amount()+(int)(fill ? moved : -moved));
                exchange(player,hand,result);
                completed++;
                if (moved != limit) break;
            }
        } finally {
            if (completed > 0) LAST.put(player,new Click(level.dimension(),pos.immutable(),level.getGameTime(),player.getItemInHand(hand)));
            else if (last == null) LAST.remove(player);
            else LAST.put(player,last);
        }
        if (completed == 0) return EventResult.interruptFalse();
        player.containerMenu.broadcastChanges();
        return EventResult.interruptTrue();
    }

    private static EventResult useWorld(Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (!isCell(stack) || player.isSpectator()) return EventResult.pass();
        Level level = player.level();
        var origin = player.getEyePosition();
        var target = origin.add(player.getViewVector(1).scale(player.blockInteractionRange()));
        var hit = level.clip(new ClipContext(origin, target, ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, player));
        if (hit.getType() != HitResult.Type.BLOCK) return EventResult.pass();
        var pos = hit.getBlockPos();
        var side = hit.getDirection();
        if (!mayUse(player, pos, side, stack)) return EventResult.interruptFalse();
        // A failed or denied tank interaction must not pour the same cell into an adjacent world block.
        if (level.getBlockEntity(pos) != null) return EventResult.pass();
        var before = stack.copy();
        Predicate<ItemStack> ready = next -> player.level() == level && player.getItemInHand(hand) == stack
                && ItemStack.matches(stack,before) && ExternalCells.room(player,stack,next);
        var result = transfer(level, pos, stack, ready);
        if (result.isEmpty() && !key(stack).equals(EMPTY)) {
            pos = pos.relative(side);
            if (!mayUse(player, pos, side, stack)) return EventResult.interruptFalse();
            result = transfer(level, pos, stack, ready);
        }
        if (result.isEmpty()) return EventResult.pass();
        if (!level.isClientSide()) exchange(player, hand, result);
        return EventResult.interruptTrue();
    }

    public static ItemStack transfer(Level level, BlockPos pos, ItemStack stack) {
        return transfer(level,pos,stack,ignored -> true);
    }

    private static ItemStack transfer(Level level, BlockPos pos, ItemStack stack, Predicate<ItemStack> ready) {
        if (!isCell(stack) || !level.isLoaded(pos) || !level.isInWorldBounds(pos)) return ItemStack.EMPTY;
        var state = level.getBlockState(pos);
        if (state.hasBlockEntity()) return ItemStack.EMPTY;
        var cells = NativeCells.resolve();
        var held = cells.read(stack);
        if (held == null || !held.patch().isEmpty()) return ItemStack.EMPTY;
        if (held.amount() == 0) {
            if (!(state.getBlock() instanceof LiquidBlock) || !state.getFluidState().isSource()) return ItemStack.EMPTY;
            var fluid = state.getFluidState().getType();
            var filled = cells.write(stack,fluid,DataComponentPatch.EMPTY,1000);
            if (filled.isEmpty() || !ready.test(filled)) return ItemStack.EMPTY;
            if (level.isClientSide()) return filled;
            if (!level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState())) return ItemStack.EMPTY;
            level.playSound(null, pos, fluid == Fluids.LAVA ? SoundEvents.BUCKET_FILL_LAVA : SoundEvents.BUCKET_FILL,
                    SoundSource.BLOCKS, 1, 1);
            level.gameEvent(null, GameEvent.FLUID_PICKUP, pos);
            return filled;
        }
        if (held.amount() != 1000) return ItemStack.EMPTY;
        var fluid = held.fluid();
        var placed = fluid.defaultFluidState().createLegacyBlock();
        if (!(placed.getBlock() instanceof LiquidBlock) || placed.getFluidState().getType() != fluid
                || !placed.getFluidState().isSource()) return ItemStack.EMPTY;
        if (!state.getFluidState().isEmpty() || !state.canBeReplaced(fluid)) return ItemStack.EMPTY;
        var result = cells.write(stack,fluid,DataComponentPatch.EMPTY,0);
        if (result.isEmpty() || !ready.test(result)) return ItemStack.EMPTY;
        if (!level.isClientSide() && !pour(level, pos, fluid)) return ItemStack.EMPTY;
        return result;
    }

    private static boolean pour(Level level, BlockPos pos, Fluid fluid) {
        // The old hot liquids used Material.WATER too. Steam and weightless gases did not.
        if ((fluid == Fluids.WATER || FluidContent.waterMaterial(fluid))
                && level.environmentAttributes().getValue(EnvironmentAttributes.WATER_EVAPORATES, pos)) {
            level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, .5f, 2.6f);
            if (level instanceof ServerLevel server)
                server.sendParticles(ParticleTypes.LARGE_SMOKE, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5,
                        8, .3, .3, .3, 0);
            return true;
        }
        var old = level.getBlockState(pos);
        var source = fluid.defaultFluidState().createLegacyBlock();
        if (!level.setBlockAndUpdate(pos, source)) return false;
        if (!old.isAir()) Block.dropResources(old, level, pos);
        level.playSound(null, pos, fluid == Fluids.LAVA ? SoundEvents.BUCKET_EMPTY_LAVA : SoundEvents.BUCKET_EMPTY,
                SoundSource.BLOCKS, 1, 1);
        level.gameEvent(null, GameEvent.FLUID_PLACE, pos);
        return true;
    }

    private WorldCells() {}
}
