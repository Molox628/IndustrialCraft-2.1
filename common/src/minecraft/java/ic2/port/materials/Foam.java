package ic2.port.materials;

import ic2.port.MachineContainers;
import ic2.port.energy.WireEntity;
import ic2.port.equipment.Controls;
import ic2.port.fluids.WorldCells;
import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.BlockHitResult;

final class Foam extends Block {
    private final boolean reinforced;

    Foam(Properties properties, boolean reinforced) {
        super(properties.noCollision().noOcclusion().randomTicks().strength(0.01f, 6).sound(BlockSoundSets.WOOL));
        this.reinforced = reinforced;
    }

    private static Block block(String name) {
        return BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("ic2", name)).orElseThrow();
    }

    private boolean harden(Level level, BlockPos pos) {
        var state = reinforced ? block("reinforced_stone").defaultBlockState()
                : ConstructionWall.paint(block("wall").defaultBlockState(), net.minecraft.world.item.DyeColor.LIGHT_GRAY);
        return level.setBlock(pos, state, UPDATE_ALL);
    }

    @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int speed = level.getGameRules().get(GameRules.RANDOM_TICK_SPEED);
        int light = level.getMaxLocalRawBrightness(pos);
        for (Direction side : Direction.values()) {
            var neighbor = pos.relative(side);
            if (level.isLoaded(neighbor)) light = Math.max(light, level.getMaxLocalRawBrightness(neighbor));
        }
        int seconds = (reinforced ? 600 : 300) * (16 - light);
        if (speed > 0 && random.nextFloat() < 4096f / (20f * seconds * speed)) harden(level, pos);
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.getItem() != Items.SAND || player.isSpectator() || !level.mayInteract(player,pos)
                || !player.mayUseItemAt(pos,hit.getDirection(),stack)) return InteractionResult.PASS;
        if (!level.isClientSide() && harden(level, pos)) stack.consume(1, player);
        return InteractionResult.SUCCESS;
    }

    static final class Sprayer extends Item {
        private enum Target { FREE, SCAFFOLD, CABLE }
        private static final String SINGLE = "ic2Single";
        Sprayer(Properties properties) { super(properties.stacksTo(1)); }

        private static boolean single(ItemStack stack) {
            return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getBooleanOr(SINGLE,false);
        }

        @Override public InteractionResult use(Level level,Player player,InteractionHand hand) {
            if (!Controls.mode(player) || player.isSpectator()) return InteractionResult.PASS;
            if (!level.isClientSide()) {
                var stack = player.getItemInHand(hand);
                boolean next = !single(stack);
                CustomData.update(DataComponents.CUSTOM_DATA,stack,tag -> tag.putBoolean(SINGLE,next));
                player.sendOverlayMessage(Component.translatable("ic2.tooltip.mode",
                        Component.translatable(next ? "ic2.tooltip.mode.single" : "ic2.tooltip.mode.normal")));
            }
            return InteractionResult.SUCCESS;
        }

        private static boolean allowed(Level level,BlockPos pos,Player player,Direction face,ItemStack tool) {
            return level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos) && level.isLoaded(pos)
                    && level.mayInteract(player,pos) && player.mayUseItemAt(pos,face,tool);
        }

        private static boolean matches(Level level,BlockPos pos,Target target) {
            var state = level.getBlockState(pos);
            return switch (target) {
                case SCAFFOLD -> state.getBlock() instanceof ScaffoldBlock;
                case CABLE -> level.getBlockEntity(pos) instanceof WireEntity wire && !wire.isFoamed();
                case FREE -> !state.hasBlockEntity() && state.canBeReplaced();
            };
        }

        private static boolean place(Level level,BlockPos pos,Target target) {
            if (target == Target.CABLE)
                return level.getBlockEntity(pos) instanceof WireEntity wire && wire.foam();
            var old = level.getBlockState(pos);
            boolean metal = old.getBlock() instanceof ScaffoldBlock scaffold && scaffold.metal;
            if (!level.setBlock(pos,block(metal ? "reinforced_foam" : "foam").defaultBlockState(),UPDATE_ALL)) return false;
            if (target == Target.SCAFFOLD) {
                if (!metal) Block.dropResources(old,level,pos);
                else if (old.is(block("reinforced_iron_scaffold")))
                    Block.popResource(level,pos,new ItemStack(block("iron_fence")));
            }
            return true;
        }

        private static boolean refill(Level level,BlockPos clicked,Player player,InteractionHand hand,ItemStack tool,int amount) {
            if (amount > FoamSupply.TOOL-1000) return false;
            var hit = getPlayerPOVHitResult(level,player,ClipContext.Fluid.SOURCE_ONLY);
            var pos = hit.getBlockPos();
            if (hit.getType()!=HitResult.Type.BLOCK || pos.equals(clicked)
                    || !allowed(level,pos,player,hit.getDirection(),tool)) return false;
            var fluid = level.getFluidState(pos);
            if (!fluid.isSource() || !BuiltInRegistries.FLUID.getKey(fluid.getType()).equals(MaterialContent.id("construction_foam")))
                return false;
            // Reuse the whole-bucket source transaction without creating an item in the player's inventory.
            var empty = new ItemStack(BuiltInRegistries.ITEM.getOptional(MaterialContent.id("fluid_cell")).orElseThrow());
            if (WorldCells.transfer(level,pos,empty).isEmpty()) return false;
            player.setItemInHand(hand,MachineContainers.withPortableAmount(tool,amount+1000));
            return true;
        }

        @Override public InteractionResult useOn(UseOnContext context) {
            var level = context.getLevel();
            var player = context.getPlayer();
            if (player == null || player.isSpectator() || Controls.mode(player)) return InteractionResult.PASS;
            var clicked = context.getClickedPos();
            var face = context.getClickedFace();
            var tool = context.getItemInHand();
            if (tool.getCount()!=1 || !player.isAlive() || !player.isWithinBlockInteractionRange(clicked,1)
                    || !allowed(level,clicked,player,face,tool)) return InteractionResult.FAIL;
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            var pack = player.getItemBySlot(EquipmentSlot.CHEST);
            boolean hasPack = pack.getCount()==1 && BuiltInRegistries.ITEM.getKey(pack.getItem()).equals(MaterialContent.id("cf_pack"));
            var supply = new FoamSupply(MachineContainers.portableAmount("ic2:foam_sprayer",tool),
                    hasPack ? MachineContainers.portableAmount("ic2:cf_pack",pack) : 0);
            if (!supply.valid()) return InteractionResult.FAIL;
            if (refill(level,clicked,player,context.getHand(),tool,supply.tool())) return InteractionResult.SUCCESS;
            int limit = supply.limit(single(tool));
            if (limit == 0) return InteractionResult.FAIL;

            Target target = matches(level,clicked,Target.SCAFFOLD) ? Target.SCAFFOLD
                    : matches(level,clicked,Target.CABLE) ? Target.CABLE : Target.FREE;
            var queue = new ArrayDeque<BlockPos>();
            var selected = new LinkedHashSet<BlockPos>();
            var excluded = Direction.getApproximateNearest(player.getViewVector(1)).getOpposite();
            queue.add(target == Target.FREE ? clicked.relative(face) : clicked);
            while (!queue.isEmpty() && selected.size() < limit) {
                var pos = queue.remove();
                if (selected.contains(pos) || !allowed(level,pos,player,face,tool) || !matches(level,pos,target)) continue;
                selected.add(pos);
                for (Direction dir : Direction.values()) if (dir != excluded) queue.add(pos.relative(dir));
            }
            int placed = 0;
            for (var pos : selected) {
                if (level.isLoaded(pos) && matches(level,pos,target) && place(level,pos,target)) placed++;
            }
            if (placed == 0) return InteractionResult.PASS;
            var remaining = supply.after(placed);
            if (remaining.pack() != supply.pack())
                player.setItemSlot(EquipmentSlot.CHEST,MachineContainers.withPortableAmount(pack,remaining.pack()));
            if (remaining.tool() != supply.tool())
                player.setItemInHand(context.getHand(),MachineContainers.withPortableAmount(tool,remaining.tool()));
            player.getInventory().setChanged();
            return InteractionResult.SUCCESS;
        }
    }
}
