package ic2.port.equipment;

import ic2.port.energy.EnergizedItem;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Vanilla loot predicates test for minecraft:shears by item ID. Only adapt the loot context. */
public final class ChainsawShearing {
    static final TagKey<Block> SHEARABLE = TagKey.create(Registries.BLOCK, EquipmentContent.id("chainsaw_shearable"));

    static boolean enabled(ItemStack tool, BlockState state) {
        return tool.getItem() instanceof ElectricTool electric && electric.gear == Gear.CHAINSAW
                && ChargedGear.mode(tool) == 0 && EnergizedItem.charge(tool) >= Gear.CHAINSAW.cost
                && state.is(SHEARABLE);
    }

    public static ItemStack lootTool(BlockState state, ItemStack beforeMining) {
        if (!enabled(beforeMining, state)) return beforeMining;
        var shears = new ItemStack(Items.SHEARS);
        shears.copyFrom(DataComponents.ENCHANTMENTS, beforeMining);
        return shears;
    }

    private ChainsawShearing() {}
}
