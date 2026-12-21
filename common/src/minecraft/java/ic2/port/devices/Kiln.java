package ic2.port.devices;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** A hollow 3×3×3 refractory shell. Only the front controller advances the operation. */
final class Kiln {
    private static boolean formed(Level level,BlockPos center,DeviceEntity controller) {
        if (!level.isEmptyBlock(center)) return false;
        for (var p : BlockPos.betweenClosed(center.offset(-1,-1,-1),center.offset(1,1,1))) {
            if (p.getX()==center.getX() && p.getZ()==center.getZ() || p.equals(controller.getBlockPos())) continue;
            if (!level.getBlockState(p).is(DeviceContent.bricks.get())) return false;
        }
        return true;
    }

    static boolean run(Level level,DeviceEntity controller) {
        BlockPos center=controller.getBlockPos().relative(controller.getBlockState().getValue(HORIZONTAL_FACING).getOpposite());
        if (!level.hasChunksAt(center.offset(-1,-1,-1),center.offset(1,1,1))) return false;
        if (!(level.getBlockEntity(center.above()) instanceof DeviceEntity hatch) || !hatch.name.equals(DeviceLayout.HATCH)
                || !(level.getBlockEntity(center.below()) instanceof DeviceEntity grate) || !grate.name.equals(DeviceLayout.GRATE)
                || !formed(level,center,controller)) {
            return apply(controller,KilnCycle.advance(controller.progress,controller.kilnRecipe,false,"",false));
        }
        ItemStack item=hatch.getItem(0);
        boolean coal=item.is(Items.COAL);
        String input=item.isEmpty() ? "" : coal ? KilnCycle.COAL : item.is(ItemTags.LOGS) ? KilnCycle.LOG : "invalid";
        ItemStack product=new ItemStack(coal ? DeviceContent.coke.get() : Items.CHARCOAL);
        int amount=KilnCycle.creosote(coal);
        boolean space=!grate.nativeTransferPending() && controller.canProduce(product)
                && grate.input.fill("ic2:creosote",amount,true)==amount;
        var cycle=KilnCycle.advance(controller.progress,controller.kilnRecipe,true,input,space);
        if (cycle.finished()) {
            hatch.removeItem(0,1);
            hatch.setChanged();
            controller.produce(product);
            grate.input.fill("ic2:creosote",amount,false);
            grate.setChanged();
        }
        return apply(controller,cycle);
    }

    private static boolean apply(DeviceEntity controller,KilnCycle cycle) {
        if (controller.progress!=cycle.progress() || !controller.kilnRecipe.equals(cycle.recipe())) {
            controller.progress=cycle.progress();
            controller.kilnRecipe=cycle.recipe();
            controller.setChanged();
        }
        return cycle.active();
    }
    private Kiln() {}
}
