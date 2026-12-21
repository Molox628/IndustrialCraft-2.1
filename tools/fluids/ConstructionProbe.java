package ic2test.cells;

import com.mojang.authlib.GameProfile;
import dev.architectury.event.events.common.InteractionEvent;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static net.minecraft.world.InteractionHand.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

final class ConstructionProbe extends Player {
    private static final BlockPos POS = new BlockPos(7, 215, 7);
    private final ServerLevel world;
    private ConstructionProbe(ServerLevel world) {
        super(world,new GameProfile(UUID.randomUUID(),"Builder"));
        this.world = world;
        setPos(7.5,214,5.5);
    }
    @Override public GameType gameMode() { return GameType.SURVIVAL; }
    static void verify(ServerLevel level) {
        var player = new ConstructionProbe(level);
        player.lamp();
        player.spray();
        player.tree();
    }
    private static void check(boolean pass,String why) {
        if (!pass) throw new AssertionError("Construction: "+why);
    }
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("ic2",name); }
    private static ItemStack item(String name) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(id(name)).orElseThrow());
    }
    private static CompoundTag data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
    }
    private CompoundTag tile() { return world.getBlockEntity(POS).saveCustomOnly(world.registryAccess()); }
    private void lamp() {
        check(world.isEmptyBlock(POS) && world.isEmptyBlock(POS.south()),"site occupied");
        var lamp = BuiltInRegistries.BLOCK.getOptional(id("luminator_flat")).orElseThrow().defaultBlockState();
        check(lamp.getLightEmission()==0 && lamp.setValue(LIT,true).getLightEmission()==15,"light levels");
        for (Direction face:Direction.values()) {
            var plate=lamp.setValue(FACING,face);
            var box=plate.getShape(world,POS).bounds();
            check(box.equals(plate.getCollisionShape(world,POS).bounds()),"collision "+face);
            for (var axis:Direction.Axis.values()) {
                double min=axis==face.getAxis() && face.getAxisDirection()==Direction.AxisDirection.NEGATIVE ? 15/16.0:0;
                double max=axis==face.getAxis() && face.getAxisDirection()==Direction.AxisDirection.POSITIVE ? 1/16.0:1;
                check(box.min(axis)==min && box.max(axis)==max,"shape "+face+" "+axis);
            }
        }
        try {
            world.setBlockAndUpdate(POS.south(),Blocks.STONE.defaultBlockState());
            world.setBlockAndUpdate(POS,lamp);
            var hit=new BlockHitResult(Vec3.atCenterOf(POS),Direction.NORTH,POS,false);
            var battery=item("charging_re_battery");
            CustomData.update(DataComponents.CUSTOM_DATA,battery,t->t.putInt("ic2Charge",14000));
            setItemInHand(OFF_HAND,battery);
            check(lamp.useItemOn(battery,world,this,OFF_HAND,hit).consumesAction(),"battery click");
            check(data(battery).getIntOr("ic2Charge",0)==4000 && tile().getIntOr("ic2QuarterEu",0)==40000
                    && !tile().getBooleanOr("invert",true),"manual transfer");
            lamp.useItemOn(battery,world,this,OFF_HAND,hit);
            check(data(battery).getIntOr("ic2Charge",0)==4000 && tile().getBooleanOr("invert",false),"full tank click");
            var wrench=item("wrench");
            setItemInHand(MAIN_HAND,wrench);
            check(InteractionEvent.RIGHT_CLICK_BLOCK.invoker().click(this,MAIN_HAND,POS,Direction.NORTH).isTrue()
                    && wrench.getDamageValue()==1 && world.getBlockState(POS).equals(lamp)
                    && !tile().getBooleanOr("invert",true),"invert without detaching");
            world.setBlockAndUpdate(POS,Blocks.AIR.defaultBlockState());
            world.setBlockAndUpdate(POS,lamp);
            var high=item("energy_crystal");
            CustomData.update(DataComponents.CUSTOM_DATA,high,t->t.putInt("ic2Charge",500));
            setItemInHand(OFF_HAND,high);
            lamp.useItemOn(high,world,this,OFF_HAND,hit);
            check(data(high).getIntOr("ic2Charge",0)==500 && tile().getIntOr("ic2QuarterEu",-1)==0
                    && tile().getBooleanOr("invert",false),"tier limit");
            for (var type:new EntityType<?>[]{EntityTypes.ZOMBIE,EntityTypes.CREEPER,EntityTypes.PIG}) {
                var entity=type.create(world,EntitySpawnReason.COMMAND);
                entity.setRemainingFireTicks(0);
                lamp.entityInside(world,POS,entity,InsideBlockEffectApplier.NOOP,true);
                check(entity.getRemainingFireTicks()==0,"inactive collision");
                lamp.setValue(LIT,true).entityInside(world,POS,entity,InsideBlockEffectApplier.NOOP,true);
                check(entity.getRemainingFireTicks()==(type==EntityTypes.ZOMBIE?400:type==EntityTypes.CREEPER?200:0),
                      "burn duration "+type+" "+entity.getRemainingFireTicks());
                entity.discard();
            }
        } finally {
            world.setBlockAndUpdate(POS,Blocks.AIR.defaultBlockState());
            world.setBlockAndUpdate(POS.south(),Blocks.AIR.defaultBlockState());
        }
    }
    private static Block block(String name) { return BuiltInRegistries.BLOCK.getOptional(id(name)).orElseThrow(); }
    private void equip(int shots, int remainder, int reserve, boolean single) {
        var tool = item("foam_sprayer");
        CustomData.update(DataComponents.CUSTOM_DATA,tool,t -> {
            t.putInt("ic2Foam",shots);
            t.putInt("ic2FoamRemainder",remainder);
            t.putInt("serial",177);
            t.putBoolean("ic2Single",single);
        });
        var pack = item("cf_pack");
        CustomData.update(DataComponents.CUSTOM_DATA,pack,t->t.putInt("ic2Tank",reserve));
        setItemInHand(MAIN_HAND,tool);
        setItemSlot(EquipmentSlot.CHEST,pack);
    }
    private void balance(int shots,int rest,int reserve) {
        var tag = data(getItemInHand(MAIN_HAND));
        var pack = data(getItemBySlot(EquipmentSlot.CHEST));
        check(tag.getIntOr("ic2Foam",-1)==shots && tag.getIntOr("ic2FoamRemainder",-1)==rest
                && tag.getIntOr("serial",0)==177 && pack.getIntOr("ic2Tank",-1)==reserve,
                "foam balance "+tag+" pack="+pack);
    }
    private boolean sprayAt(BlockPos pos) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos),Direction.NORTH,pos,false);
        return getItemInHand(MAIN_HAND).useOn(new UseOnContext(this,MAIN_HAND,hit)).consumesAction();
    }
    private int drops(String name) {
        var item = name.equals("stick") ? Items.STICK : item(name).getItem();
        return world.getEntitiesOfClass(ItemEntity.class,new AABB(POS).inflate(4))
                .stream().map(ItemEntity::getItem).filter(s->s.is(item)).mapToInt(ItemStack::getCount).sum();
    }
    private BlockPos denied;
    @Override public boolean mayUseItemAt(BlockPos pos,Direction side,ItemStack stack) {
        return !pos.equals(denied) && super.mayUseItemAt(pos,side,stack);
    }
    private void clearFoam() {
        for (var pos:BlockPos.betweenClosed(POS.offset(-3,-3,-3),POS.offset(3,3,3)))
            if (!world.isEmptyBlock(pos)) world.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
        for (var drop:world.getEntitiesOfClass(ItemEntity.class,new AABB(POS).inflate(4))) drop.discard();
    }
    private void spray() {
        for (var pos:BlockPos.betweenClosed(POS.offset(-3,-3,-3),POS.offset(3,3,3)))
            check(world.isEmptyBlock(pos),"foam site occupied "+pos);
        try {
            setYRot(0); setYHeadRot(0);
            setXRot(0);
            world.setBlockAndUpdate(POS.south(),Blocks.STONE.defaultBlockState());
            equip(0,99,99,false);
            var spare = item("cf_cell");
            setItemInHand(OFF_HAND,spare);
            check(!sprayAt(POS.south()) && getItemInHand(OFF_HAND)==spare && !spare.isEmpty(),"do not auto-open cells");
            balance(0,99,99);
            equip(10,41,353,false);
            denied = POS.west();
            check(sprayAt(POS.south()),"normal spray");
            int count=0;
            for (var pos:BlockPos.betweenClosed(POS.offset(-3,-3,-3),POS.offset(3,3,3))) {
                if (!world.getBlockState(pos).is(block("foam"))) continue;
                check(pos.getZ()>=POS.getZ() && !pos.equals(denied),"protected side or back spray "+pos+" view="+getViewVector(1));
                count++;
            }
            check(count==10,"normal placement count "+count);
            balance(3,94,0);
            denied=null;
            var wet=world.getBlockState(POS);
            check(wet.getCollisionShape(world,POS).isEmpty(),"wet collision");
            var hit=new BlockHitResult(Vec3.atCenterOf(POS),Direction.NORTH,POS,false);
            var sand=new ItemStack(Items.SAND,2);
            setItemInHand(OFF_HAND,sand);
            check(wet.useItemOn(sand,world,this,OFF_HAND,hit).consumesAction()
                    && sand.getCount()==1 && world.getBlockState(POS).is(block("wall")),"sand hardening");
            clearFoam();

            equip(4,77,0,true);
            world.setBlockAndUpdate(POS,block("reinforced_wood_scaffold").defaultBlockState());
            world.setBlockAndUpdate(POS.east(),block("reinforced_iron_scaffold").defaultBlockState());
            check(sprayAt(POS) && world.getBlockState(POS).is(block("foam"))
                    && world.getBlockState(POS.east()).is(block("reinforced_iron_scaffold")),"single scaffold");
            balance(3,77,0);
            check(drops("wood_scaffold")==1 && drops("stick")==2,"wood recovery");
            check(sprayAt(POS.east()) && world.getBlockState(POS.east()).is(block("reinforced_foam"))
                    && drops("iron_fence")==1 && drops("iron_scaffold")==0,"iron recovery");
            balance(2,77,0);
            check(!sprayAt(POS.east().south()),"blocked outlet");
            balance(2,77,0);
            clearFoam();

            equip(70,0,0,false);
            world.setBlockAndUpdate(POS.south(),Blocks.STONE.defaultBlockState());
            world.setBlockAndUpdate(POS,block("construction_foam").defaultBlockState());
            check(sprayAt(POS.south()) && world.isEmptyBlock(POS), "drain one source");
            balance(80,0,0);
            clearFoam();
            equip(7,21,120,false);
            var cable=block("insulated_tin_cable");
            world.setBlockAndUpdate(POS,cable.defaultBlockState());
            world.setBlockAndUpdate(POS.east(),cable.defaultBlockState());
            check(sprayAt(POS),"cable coating");
            balance(6,41,0);
            check(world.getBlockState(POS).is(cable) && tile().getIntOr("ic2Foam",0)==1
                    && world.getBlockEntity(POS.east()).saveCustomOnly(world.registryAccess()).getIntOr("ic2Foam",0)==1,
                    "preserve both wires");
        } finally {
            clearFoam();
        }
    }

    private void tree() {
        var sapling = block("rubber_sapling");
        var log = block("rubber_wood");
        var wet = log.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.NORTH);
        var resin=log.getStateDefinition().getProperty("resin");
        wet=wet.setValue((net.minecraft.world.level.block.state.properties.IntegerProperty)resin,2);
        var origin=POS.below();
        var tip=POS.offset(3,12,3);
        for (var pos:BlockPos.betweenClosed(POS.offset(-3,-1,-3),tip))
            check(world.isEmptyBlock(pos),"tree plot occupied "+pos);
        try {
            world.setBlockAndUpdate(origin,Blocks.DIRT.defaultBlockState());
            world.setBlockAndUpdate(POS,sapling.defaultBlockState());
            var meal=new ItemStack(Items.BONE_MEAL,2);
            setItemInHand(MAIN_HAND,meal);
            var hit=new BlockHitResult(Vec3.atCenterOf(POS),Direction.NORTH,POS,false);
            check(meal.useOn(new UseOnContext(this,MAIN_HAND,hit)).consumesAction() && meal.getCount()==1
                    && world.getBlockState(POS).is(log),"one bone meal");
            int height=0;
            while (height<10 && world.getBlockState(POS.above(height)).is(log)) height++;
            check(height>=4 && height<=8 && world.getBlockState(POS.above(height)).is(block("rubber_leaves")),
                  "trunk / crown "+height);
            world.setBlockAndUpdate(POS,Blocks.STONE.defaultBlockState());
            for (var side : Direction.values()) {
                var stack=item("rubber_wood");
                setItemInHand(MAIN_HAND,stack);
                var place=new BlockHitResult(Vec3.atCenterOf(POS),side,POS,false);
                world.setBlockAndUpdate(POS.relative(side),Blocks.AIR.defaultBlockState());
                check(stack.useOn(new UseOnContext(this,MAIN_HAND,place)).consumesAction()
                        && stack.isEmpty() && world.getBlockState(POS.relative(side)).getValue(AXIS)==side.getAxis(),
                        "placed log "+side);
            }
            world.setBlockAndUpdate(POS,wet);
            var tap=item("treetap");
            setItemInHand(MAIN_HAND,tap);
            var use=new UseOnContext(this,MAIN_HAND,hit);
            denied=POS;
            check(!tap.useOn(use).consumesAction() && drops("resin")==0 && tap.getDamageValue()==0
                    && world.getBlockState(POS)==wet,"protected tree");
            denied=null;
            check(!tap.useOn(new UseOnContext(this,MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(POS),Direction.EAST,POS,false)))
                    .consumesAction() && drops("resin")==0 && tap.getDamageValue()==0,"wrong face");
            check(tap.useOn(use).consumesAction() && tap.getDamageValue()==1
                    && world.getBlockState(POS)!=wet,"manual draw and dry");
            int first=drops("resin");
            check(first>=1 && first<=3,"manual resin "+first);
            world.setBlockAndUpdate(POS,wet);
            var electric=item("electric_treetap");
            setItemInHand(MAIN_HAND,electric);
            CustomData.update(DataComponents.CUSTOM_DATA,electric,t->t.putInt("ic2Charge",49));
            check(!electric.useOn(new UseOnContext(this,MAIN_HAND,hit)).consumesAction() && drops("resin")==first
                    && world.getBlockState(POS)==wet,"no free draw");
            CustomData.update(DataComponents.CUSTOM_DATA,electric,t->t.putInt("ic2Charge",60));
            check(electric.useOn(new UseOnContext(this,MAIN_HAND,hit)).consumesAction()
                    && data(electric).getIntOr("ic2Charge",0)==10 && drops("resin")>=first+1
                    && drops("resin")<=first+3 && world.getBlockState(POS)!=wet,"electric draw");
        } finally {
            for (var pos : BlockPos.betweenClosed(POS.offset(-3,-1,-3),tip))
                if (!world.isEmptyBlock(pos)) world.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
            clearFoam();
        }
    }
}
