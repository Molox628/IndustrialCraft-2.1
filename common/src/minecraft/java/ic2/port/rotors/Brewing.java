package ic2.port.rotors;

import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.InteractionEvent;
import ic2.port.transport.FluidSlots;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/** Server interactions for TileEntityBarrel. The solid block is the authority for the installed tap. */
final class Brewing {
    private static final Identifier TAP=Identifier.parse("ic2:treetap");
    private final WorldMachine owner;
    private Barrel recipe=new Barrel();
    private ItemStack tap=ItemStack.EMPTY;
    private boolean mounted;

    Brewing(WorldMachine owner) { this.owner=owner; }

    static void register() {
        InteractionEvent.LEFT_CLICK_BLOCK.register((player,hand,pos,side) -> {
            if (!(player.level() instanceof ServerLevel level) || !level.isLoaded(pos)
                    || !level.getBlockState(pos).is(WorldContent.barrel.get())) return EventResult.pass();
            if (permitted(player,pos,hand,side) && level.getBlockEntity(pos) instanceof WorldMachine tile
                    && tile.brewing!=null) tile.brewing.take(level);
            return EventResult.interruptFalse();
        });
        // Sneaking with an item skips the normal block hook. Route only brewing inputs down this path.
        InteractionEvent.RIGHT_CLICK_BLOCK.register((player,hand,pos,side) -> {
            var level=player.level();
            if (!player.isShiftKeyDown() || !level.isLoaded(pos) || !level.getBlockState(pos).is(WorldContent.barrel.get())
                    || !ingredient(player.getItemInHand(hand))) return EventResult.pass();
            if (!permitted(player,pos,hand,side)) return EventResult.interruptFalse();
            if (!level.isClientSide() && level.getBlockEntity(pos) instanceof WorldMachine tile)
                tile.interact(player,hand,side);
            return EventResult.interruptTrue();
        });
    }

    static boolean permitted(Player player,BlockPos pos,InteractionHand hand,Direction side) {
        var level=player.level();
        return side!=null && !player.isSpectator() && player.mayBuild() && level.isLoaded(pos)
                && player.isWithinBlockInteractionRange(pos,1.0) && level.mayInteract(player,pos)
                && player.mayUseItemAt(pos,side,player.getItemInHand(hand));
    }

    private static String id(ItemStack item) {
        return item.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(item.getItem()).toString();
    }

    static boolean ingredient(ItemStack stack) {
        return switch (id(stack)) {
            case "ic2:treetap","ic2:empty_mug","minecraft:sugar_cane","minecraft:wheat","ic2:hops" -> true;
            default -> FluidSlots.accepts(stack,false,"minecraft:water") || BarrelWater.contains(stack);
        };
    }

    void install(Barrel saved) {
        recipe=saved;
        mounted=true;
        owner.setChanged();
    }

    void tick() {
        if (recipe.amount<=0 || owner.getBlockState().getValue(LIT)) return;
        recipe.tick();
        owner.setChanged();
    }

    private void take(ServerLevel level) {
        var pos=owner.getBlockPos();
        var state=owner.getBlockState();
        if (owner.isRemoved() || level.getBlockState(pos)!=state) return;
        if (state.getValue(LIT)) {
            if (!level.setBlockAndUpdate(pos,state.setValue(LIT,false))) return;
            // Old 26.4 saves had only the lit flag. New worlds also retain the actual tap's wear.
            var returned=tap.isEmpty() ? new ItemStack(BuiltInRegistries.ITEM.getValue(TAP)) : tap;
            tap=ItemStack.EMPTY;
            recipe.pour();
            owner.setChanged();
            Block.popResource(level,pos,returned);
        } else {
            // A pre-26.4.11 freestanding barrel did not consume a scaffold, so never create one for it.
            var replacement=mounted ? BarrelItem.scaffold() : Blocks.AIR;
            if (level.setBlockAndUpdate(pos,replacement.defaultBlockState()))
                Block.popResource(level,pos,BarrelItem.packed(recipe));
        }
    }

    boolean use(ServerLevel level,Player player,InteractionHand hand,Direction side) {
        var item=player.getItemInHand(hand);
        if (item.isEmpty() || item.getCount()>item.getMaxStackSize()) return false;
        var state=owner.getBlockState();
        boolean tapped=state.getValue(LIT);
        if (!tapped && item.is(BuiltInRegistries.ITEM.getValue(TAP)) && side.getAxis().isHorizontal()) {
            if (!level.setBlockAndUpdate(owner.getBlockPos(),state.setValue(LIT,true).setValue(HORIZONTAL_FACING,side)))
                return false;
            tap=item.copyWithCount(1);
            item.consume(1,player);
        } else if (tapped && id(item).equals("ic2:empty_mug") && state.getValue(HORIZONTAL_FACING)==side) {
            var mug=recipe.pour();
            if (mug==null) return false;
            var key=Identifier.fromNamespaceAndPath("ic2","booze_mug_"+Barrel.DRINKS[mug.beverage()]);
            var drink=new ItemStack(BuiltInRegistries.ITEM.getOptional(key).orElseThrow());
            CustomData.update(DataComponents.CUSTOM_DATA,drink,tag->{
                tag.putInt("body",mug.body());
                tag.putInt("alcohol",mug.alcohol());
                tag.putInt("progress",mug.progress());
            });
            replace(player,hand,drink);
        } else if (FluidSlots.accepts(item,false,"minecraft:water")) {
            if (!fillWater(player,hand,item)) return false;
        } else if (BarrelWater.contains(item)) {
            int space=recipe.waterRoom();
            var original=item.copy();
            var draw=BarrelWater.take(item,player.isShiftKeyDown() ? Math.min(space,1) : space,
                    player.isCreative(),()->!owner.isRemoved() && level.getBlockEntity(owner.getBlockPos())==owner
                            && owner.getBlockState()==state && space==recipe.waterRoom()
                            && ItemStack.matches(player.getItemInHand(hand),original));
            if (draw==null) return false;
            recipe.water(draw.litres());
            if (!player.isCreative()) replace(player,hand,draw.returned());
        } else {
            // Installing a tap pauses fermentation. Only the first serving locks the recipe.
            int used=recipe.add(id(item),player.isShiftKeyDown() ? 1 : item.getCount(),level.getRandom()::nextBoolean);
            if (used==0) return false;
            item.consume(used,player);
        }
        owner.setChanged();
        return true;
    }

    private boolean fillWater(Player player,InteractionHand hand,ItemStack held) {
        int space=recipe.waterRoom();
        if (space==0) return false;
        int limit=(player.isShiftKeyDown() ? 1 : space)*1000;
        // Work on one copy. If a large reservoir has a partial litre, repeat on a fresh copy with
        // the exact whole-litre limit. Do not consume any liquid on a short or failed exchange.
        var slots=new SimpleContainer(2);
        slots.setItem(0,held.copyWithCount(1));
        int moved=FluidSlots.exchange(slots,0,1,false,"minecraft:water",limit);
        if (moved<1000) return false;
        if (moved%1000!=0) {
            limit=moved/1000*1000;
            slots.setItem(0,held.copyWithCount(1));
            slots.setItem(1,ItemStack.EMPTY);
            moved=FluidSlots.exchange(slots,0,1,false,"minecraft:water",limit);
            if (moved!=limit) return false;
        }
        var result=slots.getItem(slots.getItem(0).isEmpty() ? 1 : 0);
        if (result.isEmpty()) return false;
        recipe.water(moved/1000);
        if (!player.isCreative()) replace(player,hand,result);
        return true;
    }

    private static void replace(Player player,InteractionHand hand,ItemStack result) {
        var held=player.getItemInHand(hand);
        if (held.getCount()==1) player.setItemInHand(hand,result);
        else {
            held.shrink(1);
            player.getInventory().placeItemBackInInventory(result,Prediction.SERVER_ONLY);
        }
    }

    void save(ValueOutput out) {
        out.putInt("type",recipe.type);
        out.putInt("age",recipe.age);
        out.putInt("amount",recipe.amount);
        out.putInt("wheat",recipe.wheat);
        out.putInt("hops",recipe.hops);
        out.putInt("body",recipe.body);
        out.putInt("alcohol",recipe.alcohol);
        out.putInt("stage",recipe.stage);
        out.putBoolean("opened",recipe.opened);
        out.putBoolean("ic2Mounted",mounted);
        if (!tap.isEmpty()) out.store("ic2Tap",ItemStack.CODEC,tap);
    }

    void load(ValueInput in) {
        var b=new Barrel();
        b.type=in.getIntOr("type",0);
        b.age=in.getIntOr("age",0);
        b.amount=in.getIntOr("amount",0);
        b.wheat=in.getIntOr("wheat",0);
        b.hops=in.getIntOr("hops",0);
        b.body=in.getIntOr("body",0);
        b.alcohol=in.getIntOr("alcohol",0);
        b.stage=in.getIntOr("stage",0);
        b.opened=in.getBooleanOr("opened",false);
        recipe=b.valid() ? b : new Barrel();
        mounted=in.getBooleanOr("ic2Mounted",false);
        tap=in.read("ic2Tap",ItemStack.CODEC).filter(stack->stack.getCount()==1
                && stack.is(BuiltInRegistries.ITEM.getValue(TAP))).orElse(ItemStack.EMPTY);
    }
}
