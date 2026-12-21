package ic2.port.materials;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootParams;

/** Wall colour is independent from the obscurator overlay. Dropping a wall clears only the overlay. */
public class ConstructionWall extends Block {
    public static final List<String> SAMPLES = List.of("stone","cobblestone","stone_bricks","bricks","oak_planks",
            "spruce_planks","dirt","sandstone","quartz_block","polished_andesite","iron_block","deepslate");
    static final IntegerProperty SURFACE = IntegerProperty.create("surface",0,SAMPLES.size());
    private static final EnumProperty<DyeColor> COLOR = EnumProperty.create("color", DyeColor.class);

    ConstructionWall(Properties p) {
        super(p.strength(3,18).requiresCorrectToolForDrops());
        registerDefaultState(defaultBlockState().setValue(SURFACE,0).setValue(COLOR,DyeColor.WHITE));
    }

    /** The first successful print converts a movable wall into a block entity, as in BlockWall.onRetexture. */
    static final class Printed extends ConstructionWall implements EntityBlock {
        Printed(Properties p) { super(p); }
        @Override public WallEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new WallEntity(pos, state);
        }
    }

    static boolean print(Level level, BlockPos pos, Direction side, Obscuration.Sample sample) {
        var before = level.getBlockState(pos);
        if (level.isClientSide() || !(before.getBlock() instanceof ConstructionWall) || !sample.valid()) return false;
        if (before.getBlock() instanceof Printed)
            return level.getBlockEntity(pos) instanceof WallEntity wall && wall.print(side, sample);
        var printed = BuiltInRegistries.BLOCK.getValue(MaterialContent.id("printed_wall")).withPropertiesOf(before);
        if (!level.setBlock(pos, printed, UPDATE_ALL)) return false;
        if (level.getBlockEntity(pos) instanceof WallEntity wall && wall.print(side, sample)) return true;
        if (level.getBlockState(pos) == printed) level.setBlock(pos, before, UPDATE_ALL);
        return false;
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(SURFACE,COLOR);
    }

    public static BlockState paint(BlockState state,DyeColor color) {
        return state.setValue(SURFACE,0).setValue(COLOR,color);
    }

    public static ItemStack stack(String color) {
        var item=BuiltInRegistries.ITEM.getOptional(MaterialContent.id("wall")).orElseThrow();
        return apply(new ItemStack(item), DyeColor.valueOf(color.toUpperCase(java.util.Locale.ROOT)));
    }

    private static ItemStack apply(ItemStack item,DyeColor color) {
        if (color!=DyeColor.WHITE) item.set(DataComponents.BLOCK_STATE,BlockItemStateProperties.EMPTY.with(COLOR,color));
        return item;
    }

    @Override protected List<ItemStack> getDrops(BlockState state,LootParams.Builder context) {
        var drops=super.getDrops(state,context);
        for (var entry:drops) if (entry.getItem() instanceof WallItem) apply(entry,state.getValue(COLOR));
        return drops;
    }

    @Override protected ItemStack getCloneItemStack(LevelReader level,BlockPos pos,BlockState state,boolean includeData) {
        return stack(state.getValue(COLOR).getName());
    }

    static final class WallItem extends BlockItem {
        WallItem(Block block,Properties properties) { super(block,properties); }
        @Override public Component getName(ItemStack stack) {
            DyeColor color=stack.getOrDefault(DataComponents.BLOCK_STATE,BlockItemStateProperties.EMPTY).get(COLOR);
            return Component.translatable("block.ic2.wall."+(color==null?"white":color.getName()));
        }
    }
}
