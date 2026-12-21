package ic2test.cells;

import dev.architectury.registry.registries.DeferredRegister;
import ic2.api.energy.ElectricDevice;
import ic2.api.item.IMiningDrill;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Third-party tool using only the public API of the installed mod. */
final class DrillProbe extends Item implements IMiningDrill, ElectricDevice {
    static final Identifier ID = Identifier.fromNamespaceAndPath("ic2_cell_probe", "drill");

    static void register() {
        var items = DeferredRegister.create(ID.getNamespace(), Registries.ITEM);
        items.register(ID.getPath(), DrillProbe::new);
        items.register();
    }

    private DrillProbe() {
        super(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, ID)).stacksTo(1));
    }

    @Override public int tier() { return 3; }
    @Override public int capacity() { return 100; }
    @Override public int transferLimit() { return 3; }
    @Override public boolean isCorrectToolForDrops(ItemStack stack, BlockState state) { return state.is(Blocks.STONE); }

    @Override public int energyUse(ItemStack stack, Level level, BlockPos pos, BlockState state) {
        return level.getBlockState(pos) == state && state.is(Blocks.STONE) ? 7 : -1;
    }

    @Override public int breakTime(ItemStack stack, Level level, BlockPos pos, BlockState state) {
        return data(stack).copyTag().getIntOr("invalid", 0) == 1 ? -1 : 4;
    }

    @Override public boolean breakBlock(ItemStack stack, Level level, BlockPos pos, BlockState state) {
        if (!tryUsePower(stack, 13)) return false;
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt("debit", 13));
        // The miner must roll back both this component and our debit if the tool vetoes the break.
        return data(stack).copyTag().getIntOr("reject", 0) == 0;
    }

    private static CustomData data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
    }

    static void verifyTools(Level level, BlockPos pos) {
        var state = Blocks.STONE.defaultBlockState();
        for (String name : new String[]{"drill", "diamond_drill", "iridium_drill"}) {
            var item = BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("ic2", name)).orElseThrow();
            if (!(item instanceof IMiningDrill tool)) throw new AssertionError("Missing drill interface " + name);
            var stack = new ItemStack(item);
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt("ic2Charge", 1000));
            int rate = name.equals("drill") ? 6 : name.equals("diamond_drill") ? 20 : 200;
            int ticks = name.equals("drill") ? 200 : name.equals("diamond_drill") ? 50 : 20;
            int debit = name.equals("drill") ? 50 : name.equals("diamond_drill") ? 80 : 800;
            if (tool.energyUse(stack, level, pos, state) != rate || tool.breakTime(stack, level, pos, state) != ticks
                    || tool.tryUsePower(stack, Double.NaN) || tool.tryUsePower(stack, -1)
                    || !tool.breakBlock(stack, level, pos, state)
                    || data(stack).copyTag().getIntOr("ic2Charge", 0) != 1000 - debit)
                throw new AssertionError("Invalid drill costs for " + name);
        }
    }
}
