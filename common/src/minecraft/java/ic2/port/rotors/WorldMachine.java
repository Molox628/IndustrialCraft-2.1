package ic2.port.rotors;

import ic2.api.energy.EnergyNode;
import ic2.api.item.ITerraformingBP;
import ic2.port.EnergyNetwork;
import ic2.port.IndustrialInventory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/** Keep the existing block entity ID and slot numbers. The barrel has no automation slots. */
final class WorldMachine extends IndustrialInventory implements EnergyNode {
    final Brewing brewing;
    private final TerraformerPower power = new TerraformerPower();
    private int failures, inactive;
    private BlockPos last;

    WorldMachine(BlockPos pos, BlockState state) {
        super(WorldContent.machine.get(),pos,state,1);
        brewing=state.is(WorldContent.barrel.get()) ? new Brewing(this) : null;
    }

    @Override public int[] getSlotsForFace(Direction face) { return brewing==null ? new int[]{0} : new int[0]; }
    @Override public int getMaxStackSize(ItemStack stack) {
        return stack.getItem() instanceof ITerraformingBP ? 1 : super.getMaxStackSize(stack);
    }
    @Override public boolean canPlaceItem(int slot,ItemStack item) {
        return brewing==null && slot==0 && item.getItem() instanceof ITerraformingBP;
    }
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack stack,Direction side) {
        return brewing==null && slot==0 && !(stack.getItem() instanceof ITerraformingBP);
    }
    @Override public int sinkTier() { return brewing==null ? 4 : -1; }
    @Override public int demandedEu() { return brewing==null ? power.demand() : 0; }
    @Override public void insertEu(int amount) {
        if (brewing!=null) throw new IllegalStateException("A barrel cannot receive EU");
        power.add(amount);
        setChanged();
    }

    private void active(boolean value) {
        if (getBlockState().getValue(LIT)!=value)
            level.setBlock(worldPosition,getBlockState().setValue(LIT,value),Block.UPDATE_CLIENTS);
    }

    boolean interact(Player player,InteractionHand hand,Direction side) {
        if (!(level instanceof ServerLevel server) || isRemoved() || !Brewing.permitted(player,worldPosition,hand,side)
                || level.getBlockEntity(worldPosition)!=this) return false;
        if (brewing!=null) return brewing.use(server,player,hand,side);
        var stack=player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            player.sendOverlayMessage(Component.literal(power.whole()+" / "+TerraformerPower.CAPACITY+" EU"));
        } else if (!getItem(0).isEmpty()) {
            Block.popResource(level,worldPosition,removeItemNoUpdate(0));
            setChanged();
        } else if (stack.getItem() instanceof ITerraformingBP chip) {
            var sample=stack.copyWithCount(1);
            if (!chip.canInsert(sample.copy(),player,level,worldPosition) || isRemoved() || !getItem(0).isEmpty()
                    || stack!=player.getItemInHand(hand) || !ItemStack.isSameItemSameComponents(stack,sample))
                return false;
            setItem(0,sample);
            stack.consume(1,player);
            setChanged();
        }
        return true;
    }

    void tick() {
        if (!(level instanceof ServerLevel world)) return;
        if (brewing!=null) {
            brewing.tick();
            return;
        }
        EnergyNetwork.enqueue(world,worldPosition,this);
        var stack=getItem(0);
        if (stack.getCount()!=1 || !(stack.getItem() instanceof ITerraformingBP blueprint)) {
            idle();
            return;
        }
        long price=TerraformerPower.price(blueprint.getConsume(stack.copy()));
        if (!power.ready(price)) {
            idle();
            return;
        }
        int distance=blueprint.getRange(stack.copy());
        if (distance<0 || distance>30000000) {
            idle();
            return;
        }
        active(true);
        inactive=0;
        int range=Blueprint.radius(distance,failures,last!=null);
        var r=world.getRandom();
        var target=(last==null ? worldPosition : last).offset(-r.nextInt(range+1)+r.nextInt(range+1),0,
                -r.nextInt(range+1)+r.nextInt(range+1));
        boolean success=world.getWorldBorder().isWithinBounds(target) && world.hasChunkAt(target)
                && blueprint.terraform(stack,world,target);
        if (isRemoved()) return;
        power.use(price,success);
        failures=success ? 0 : Math.min(4,failures+1);
        last=success ? target : null;
        setChanged();
    }

    private void idle() {
        if (getBlockState().getValue(LIT) && inactive++>30) active(false);
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("eu",power.whole());
        if (power.credit()>0) out.putInt("ic2TerraformCredit",power.credit());
        if (brewing!=null) brewing.save(out);
    }
    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        power.restore(in.getIntOr("eu",0),in.getIntOr("ic2TerraformCredit",0));
        if (brewing!=null) brewing.load(in);
    }
}
