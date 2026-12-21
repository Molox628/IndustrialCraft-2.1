package ic2test.cells;

import com.mojang.authlib.GameProfile;
import dev.architectury.event.events.common.CommandRegistrationEvent;
import dev.architectury.event.events.common.InteractionEvent;
import dev.architectury.registry.registries.DeferredRegister;
import ic2.api.item.ITerraformingBP;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static net.minecraft.core.Direction.*;
import static net.minecraft.world.InteractionHand.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/** Dedicated test-only fixture. Destructive terrain checks require the marker in tools/terrain_test.py. */
final class TerrainProbe extends Player {
    static final Identifier FLASK=Identifier.parse("ic2_cell_probe:water_flask");
    private static final Identifier ID=Identifier.parse("ic2_cell_probe:terraform");
    private static final BlockPos CHIP=new BlockPos(10,215,8);
    private static final BlockPos FIELD=new BlockPos(8,180,8), SITE=new BlockPos(8,215,8);
    private final ServerLevel world;
    private GameType mode=GameType.SURVIVAL;

    private TerrainProbe(ServerLevel level) {
        super(level,new GameProfile(UUID.randomUUID(),"BrewTester"));
        world=level;
        setPos(8.5,214,6.5);
    }
    @Override public GameType gameMode() { return mode; }

    /** A third-party stack implementing only IC2's public blueprint contract. */
    private static final class Sample extends Item implements ITerraformingBP {
        Sample() { super(new Item.Properties().setId(ResourceKey.create(Registries.ITEM,ID)).durability(4)); }
        @Override public double getConsume(ItemStack stack) { return 5.0; }
        @Override public int getRange(ItemStack stack) { return 0; }
        @Override public boolean canInsert(ItemStack stack,Player player,Level level,BlockPos pos) {
            return !stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getBooleanOr("veto",false);
        }
        @Override public boolean terraform(ItemStack stack,Level level,BlockPos pos) {
            require(pos.equals(CHIP),"wrong add-on target "+pos);
            int attempt=1+stack.getDamageValue();
            if (attempt==4) stack.shrink(1);
            else stack.setDamageValue(attempt);
            return attempt%2==0;
        }
    }

    static void register() {
        var items=DeferredRegister.create(ID.getNamespace(),Registries.ITEM);
        items.register(ID.getPath(),Sample::new);
        items.register(FLASK.getPath(),()->new Item(new Item.Properties()
                .setId(ResourceKey.create(Registries.ITEM,FLASK)).stacksTo(1)));
        items.register();
        CommandRegistrationEvent.EVENT.register((dispatcher,context,selection)->{
            for (String section:List.of("land","drinks","barrel","reload","chip","migration","water")) {
                dispatcher.register(Commands.literal("ic2_terrain_"+section).executes(command->{
                    var source=command.getSource();
                    if (source.getEntity()!=null || !Files.isRegularFile(Path.of("ic2-terrain.scratch"))) return 0;
                    var level=source.getLevel();
                    try {
                        var probe=new TerrainProbe(level);
                        switch (section) {
                            case "land" -> probe.land();
                            case "water" -> probe.water();
                            case "migration" -> probe.migration();
                            case "drinks" -> probe.drinks();
                            case "barrel" -> probe.barrel();
                            case "reload" -> probe.reload();
                            case "chip" -> probe.chip();
                        }
                    } catch (Exception | AssertionError e) {
                        e.printStackTrace();
                        source.sendFailure(Component.literal("IC2_TERRAIN_FAIL "+e));
                        return 0;
                    }
                    source.sendSuccess(()->Component.literal("IC2_TERRAIN_PASS_"+section),false);
                    return 1;
                }));
            }
        });
    }

    private static void require(boolean condition,String failure) {
        if (!condition) throw new AssertionError(failure);
    }

    private static Item item(String path) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("ic2",path)).orElseThrow();
    }

    private static Block block(String path) {
        return BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("ic2",path)).orElseThrow();
    }

    private static List<String[]> rows(String sheet,int count) throws Exception {
        try (var in=new BufferedReader(new InputStreamReader(
                TerrainProbe.class.getResourceAsStream(sheet+".tsv"),StandardCharsets.UTF_8))) {
            var rows=in.lines().skip(1).map(line->line.split("\t",-1)).toList();
            require(rows.size()==count,"missing rows "+sheet);
            return rows;
        }
    }

    private static Block expected(int id) {
        return switch (id) {
            case 0 -> Blocks.AIR; case 1 -> Blocks.STONE; case 2 -> Blocks.GRASS_BLOCK; case 3 -> Blocks.DIRT;
            case 6 -> Blocks.BIRCH_SAPLING; case 8,9 -> Blocks.WATER; case 12 -> Blocks.SAND;
            case 17 -> Blocks.OAK_LOG; case 18 -> Blocks.OAK_LEAVES; case 39 -> Blocks.BROWN_MUSHROOM;
            case 40 -> Blocks.RED_MUSHROOM; case 51 -> Blocks.FIRE; case 78 -> Blocks.SNOW; case 79 -> Blocks.ICE;
            case 80 -> Blocks.SNOW_BLOCK; case 87 -> Blocks.NETHERRACK; case 110 -> Blocks.MYCELIUM;
            case 121 -> Blocks.END_STONE;
            default -> throw new AssertionError("unknown block "+id);
        };
    }

    private void column(int start,int... ids) {
        for (int i=0;i<ids.length;i++) world.setBlock(FIELD.above(start+i),expected(ids[i]).defaultBlockState(),2);
    }

    private void setup(String variant) {
        for (var p : BlockPos.betweenClosed(FIELD.offset(-2,-4,-2),FIELD.offset(2,7,2)))
            if (!world.isEmptyBlock(p)) world.setBlock(p.immutable(),Blocks.AIR.defaultBlockState(),2);
        switch (variant) {
            case "blank:blank","chilling:layers" -> column(0,1);
            case "chilling:lake" -> column(-1,9,9);
            case "chilling:deep" -> {
                column(0,1,78);
                for (var d:List.of(NORTH,SOUTH,EAST,WEST)) {
                    world.setBlock(FIELD.relative(d),Blocks.STONE.defaultBlockState(),2);
                    world.setBlock(FIELD.relative(d).above(),Blocks.SNOW.defaultBlockState(),2);
                }
            }
            case "cultivation:sand","irrigation:sand" -> column(-2,12,12,12);
            case "cultivation:end" -> column(-3,121,121,121,121);
            case "desertification:sand" -> column(-3,3,3,3,2);
            case "desertification:ice" -> column(0,1,79);
            case "desertification:grass" -> column(0,2);
            case "flatification:cut" -> column(0,1,3,1);
            case "flatification:snow" -> column(0,1,78);
            case "flatification:fill" -> column(-2,1);
            case "irrigation:tree" -> {
                column(0,17);
                world.setBlock(FIELD.east(),Blocks.OAK_LEAVES.defaultBlockState(),2);
            }
            case "irrigation:fire" -> column(0,87,51);
            case "mushroom:fungus" -> {
                for (int x=-1;x<=0;x++) for (int z=-1;z<=0;z++)
                    world.setBlock(FIELD.offset(x,0,z),Blocks.DIRT.defaultBlockState(),2);
            }
            default -> throw new AssertionError("Unknown plot "+variant);
        }
        world.getRandom().setSeed(42L);
    }

    private void at(String job,BlockPos pos,String value) {
        var state=world.getBlockState(pos);
        require(state.is(expected(Integer.parseInt(value))),job+" at "+pos+" expected "+value+" found "+state);
    }

    private void land() throws Exception {
        for(int y=world.getMinY();y<FIELD.getY()-4;y++) world.setBlock(FIELD.atY(y),Blocks.AIR.defaultBlockState(),2);
        for (var r : rows("terrain",38)) {
            var chip=new ItemStack(item("tfbp_"+r[0]));
            ITerraformingBP task=(ITerraformingBP)chip.getItem();
            String variant=r[0]+":"+r[1];
            if (r[2].equals("1")) setup(variant);
            String job=variant+" #"+r[2];
            require(task.getConsume(chip)==Double.parseDouble(r[3]) && task.getRange(chip)==Integer.parseInt(r[4]),
                    job+" cost or range");
            require(task.terraform(chip,world,FIELD)==Boolean.parseBoolean(r[5]),job+" result");
            for(int i=-3;i<=3;i++) at(job,FIELD.above(i),r[i+9]);
            at(job,FIELD.north().west(),r[13]);
            at(job,FIELD.east().above(),r[14]);
            var top=world.getBlockState(FIELD.above());
            if (top.is(Blocks.SNOW)) require(top.getValue(SnowLayerBlock.LAYERS)==1+Integer.parseInt(r[15]),job+" layers");
            int n=16;
            for(int x=-1;x<=0;x++) for(int z=-1;z<=0;z++) {
                var pair=r[n++].split(",");
                at(job,FIELD.offset(x,0,z),pair[0]);
                at(job,FIELD.offset(x,1,z),pair[1]);
            }
        }
        require(world.getBiome(FIELD.getX(),FIELD.getY(),
                FIELD.getZ()).is(Biomes.MUSHROOM_FIELDS),"missing mushroom biome");
    }

    private void drinks() throws Exception {
        TerrainProbe drinker=null;
        for (var row:rows("drinks",104)) {
            if (row[5].equals("1")) {
                drinker=new TerrainProbe(world);
                drinker.getFoodData().setFoodLevel(0);
                drinker.getFoodData().setSaturation(0);
                world.getRandom().setSeed(Integer.parseInt(row[4]));
            }
            int index=Integer.parseInt(row[0]);
            String name=new String[]{"booze_mug_beer_brew","booze_mug_beer_youngster","booze_mug_beer_beer",
                    "booze_mug_beer_ale","booze_mug_beer_dragon_blood","booze_mug_beer_black_stuff","booze_mug_rum",
                    "cold_coffee","dark_coffee","coffee"}[index];
            var drink=new ItemStack(item(name));
            if (index<=6) CustomData.update(DataComponents.CUSTOM_DATA,drink,tag->{
                tag.putInt("body",Integer.parseInt(row[1]));
                tag.putInt("alcohol",Integer.parseInt(row[2]));
                tag.putInt("progress",Integer.parseInt(row[3]));
            });
            var id=name+" step "+row[5]+" seed "+row[4];
            var empty=drink.finishUsingItem(world,drinker);
            require(empty.is(item("empty_mug")) && empty.getCount()==1,id+" empty mug");
            require(drinker.getFoodData().getFoodLevel()==Integer.parseInt(row[7]) &&
                Math.abs(drinker.getFoodData().getSaturationLevel()-Float.parseFloat(row[8]))<0.0001f,id+" hunger");
            var effects=drinker.getActiveEffects().stream().map(e->BuiltInRegistries.MOB_EFFECT.getKey(e.getEffect().value())
                    +"="+e.getAmplifier()+","+e.getDuration()).sorted().collect(Collectors.joining(";"));
            require(effects.equals(row[9]),id+" expected "+row[9]+" got "+effects);
        }
    }

    private BlockHitResult hit(BlockPos pos,Direction side) {
        return new BlockHitResult(Vec3.atCenterOf(pos),side,pos,false);
    }

    private boolean place(ItemStack stack) {
        setItemInHand(MAIN_HAND,stack);
        return getMainHandItem().useOn(new UseOnContext(this,MAIN_HAND,hit(SITE,UP))).consumesAction();
    }

    private boolean use(BlockPos pos,Direction side,InteractionHand hand,ItemStack stack) {
        setItemInHand(hand,stack);
        return world.getBlockState(pos).useItemOn(stack,world,this,hand,hit(pos,side)).consumesAction();
    }

    private void attack() { attack(SITE); }

    private void attack(BlockPos pos) {
        setItemInHand(MAIN_HAND,ItemStack.EMPTY);
        var event=InteractionEvent.LEFT_CLICK_BLOCK.invoker().click(this,MAIN_HAND,pos,NORTH);
        require(!event.isEmpty(),"unhandled barrel click");
    }

    private ItemStack drop(BlockPos pos,Item expected) {
        var list=world.getEntitiesOfClass(ItemEntity.class,new AABB(pos).inflate(1));
        require(list.size()==1 && list.getFirst().getItem().is(expected)
                && list.getFirst().getItem().getCount()==1,"missing or extra drop at "+pos+": "+list);
        var out=list.getFirst().getItem().copy();
        list.getFirst().discard();
        return out;
    }

    private void amount(int n,boolean opened) {
        var data=world.getBlockEntity(SITE).saveCustomOnly(world.registryAccess());
        require(data.getIntOr("amount",-1)==n && data.getBooleanOr("opened",!opened)==opened,
                "barrel expected "+n+" opened="+opened+" got "+data);
    }

    private static ItemStack flask(int amount,int limit,boolean tagged,boolean broken) {
        var result=new ItemStack(BuiltInRegistries.ITEM.getOptional(FLASK).orElseThrow());
        result.set(DataComponents.CUSTOM_NAME,Component.literal("water test"));
        CustomData.update(DataComponents.CUSTOM_DATA,result,data->{
            data.putInt("amount",amount);
            data.putInt("limit",limit);
            data.putBoolean("tagged",tagged);
            data.putBoolean("broken",broken);
        });
        return result;
    }

    static int volume(ItemStack item) { return item.get(DataComponents.CUSTOM_DATA).copyTag().getIntOr("amount",0); }
    static int limit(ItemStack item) { return item.get(DataComponents.CUSTOM_DATA).copyTag().getIntOr("limit",0); }
    static DataComponentPatch patch(ItemStack item) {
        return item.get(DataComponents.CUSTOM_DATA).copyTag().getBooleanOr("tagged",false)
                ? TankProbe.PATCH : DataComponentPatch.EMPTY;
    }
    static ItemStack remaining(ItemStack old,int amount) {
        var result=old.copy();
        CustomData.update(DataComponents.CUSTOM_DATA,result,data->
                data.putInt("amount",amount+(data.getBooleanOr("broken",false) ? 1 : 0)));
        return result;
    }

    private void water() {
        world.setBlockAndUpdate(SITE,block("barrel").defaultBlockState());
        var taggedCell=ic2.port.fluids.NativeCells.resolve().write(new ItemStack(item("fluid_cell")),
                net.minecraft.world.level.material.Fluids.WATER,TankProbe.PATCH,1000);
        require(!taggedCell.isEmpty(),"missing component fixture");
        for (var denied:List.of(taggedCell,flask(3000,8000,true,false),flask(999,8000,false,false),
                flask(3500,999,false,false),flask(3500,8000,false,true))) {
            var before=denied.copy();
            require(!use(SITE,UP,MAIN_HAND,denied) && ItemStack.matches(before,getMainHandItem()),
                    "spent tagged, short or unbalanced flask "+before);
            amount(0,false);
        }
        var limited=flask(3654,1487,false,false);
        require(use(SITE,UP,OFF_HAND,limited) && ItemStack.matches(getOffhandItem(),flask(2654,1487,false,false)),
                "throttled water rollback and whole litre retry");
        amount(1,false);
        setShiftKeyDown(true);
        require(use(SITE,UP,MAIN_HAND,flask(7430,8000,false,false))
                && ItemStack.matches(getMainHandItem(),flask(6430,8000,false,false)),"sneak water limit");
        setShiftKeyDown(false);
        amount(2,false);
        require(use(SITE,UP,MAIN_HAND,getMainHandItem())
                && ItemStack.matches(getMainHandItem(),flask(430,8000,false,false)),"multi-litre water");
        amount(8,false);
        for (int i=0;i<3;i++) require(use(SITE,UP,MAIN_HAND,flask(7000,8000,false,false)),"water "+i);
        amount(29,false);
        require(use(SITE,UP,MAIN_HAND,flask(4000,8000,false,false))
                && ItemStack.matches(getMainHandItem(),flask(1000,8000,false,false)),"barrel overfilled");
        amount(32,false);
        require(!use(SITE,UP,MAIN_HAND,getMainHandItem()) && volume(getMainHandItem())==1000,"water lost at capacity");
        attack();
        drop(SITE,item("barrel"));
        require(world.isEmptyBlock(SITE),"foreign tank fixture not cleared");
    }

    private void barrel() {
        var shell=block("wood_scaffold").defaultBlockState();
        world.setBlockAndUpdate(SITE.below(),Blocks.STONE.defaultBlockState());
        var empty=new ItemStack(item("barrel"));
        require(!place(empty) && world.isEmptyBlock(SITE),"freestanding barrel item");
        world.setBlockAndUpdate(SITE,shell);
        require(place(empty) && empty.isEmpty() && world.getBlockState(SITE).is(block("barrel")),"mount on wood");
        require(world.getBlockState(SITE).getCloneItemStack(world,SITE,false).is(item("wood_scaffold")),"frame pick");
        mode=GameType.SPECTATOR;
        attack();
        require(world.getBlockState(SITE).is(block("barrel")),"spectator took barrel");
        mode=GameType.SURVIVAL;
        var partial=ic2.port.fluids.NativeCells.resolve().write(new ItemStack(item("fluid_cell")),
                net.minecraft.world.level.material.Fluids.WATER,net.minecraft.core.component.DataComponentPatch.EMPTY,417);
        var before=partial.copy();
        require(!use(SITE,UP,OFF_HAND,partial) && ItemStack.matches(before,getOffhandItem()),"partial water spent");
        amount(0,false);
        for(int i=0;i<3;i++) {
            require(use(SITE,UP,OFF_HAND,new ItemStack(Items.WATER_BUCKET)) && getOffhandItem().is(Items.BUCKET),
                    "water bucket return in off hand");
        }
        require(use(SITE,UP,MAIN_HAND,new ItemStack(item("water_cell"))) && getMainHandItem().is(item("fluid_cell")),
                "water cell return");
        amount(4,false);
        require(use(SITE,UP,MAIN_HAND,new ItemStack(Items.WHEAT)) && getMainHandItem().isEmpty(),"wheat");
        setShiftKeyDown(true);
        setItemInHand(OFF_HAND,new ItemStack(item("hops"),4));
        var click=InteractionEvent.RIGHT_CLICK_BLOCK.invoker().click(this,OFF_HAND,SITE,UP);
        setShiftKeyDown(false);
        require(click.isTrue() && getOffhandItem().getCount()==3,"single ingredient");
        require(!use(SITE,UP,MAIN_HAND,new ItemStack(Items.SUGAR_CANE)),"mixed rum and beer");
        var tap=new ItemStack(item("treetap"));
        tap.setDamageValue(4);
        require(!use(SITE,UP,MAIN_HAND,tap) && !tap.isEmpty(),"vertical tap accepted");
        require(use(SITE,NORTH,MAIN_HAND,tap) && tap.isEmpty() && world.getBlockState(SITE).getValue(LIT),"tap");
        var cup=new ItemStack(item("empty_mug"));
        require(!use(SITE,EAST,OFF_HAND,cup) && getOffhandItem().is(item("empty_mug")),"wrong valve face");
        require(use(SITE,NORTH,OFF_HAND,cup) && getOffhandItem().is(item("booze_mug_beer_brew")),"offhand beer");
        var drink=getOffhandItem().get(DataComponents.CUSTOM_DATA).copyTag();
        require(drink.getIntOr("body",-1)==1 && drink.getIntOr("alcohol",-1)==3,"wrong beer composition");
        amount(3,true);
        attack();
        var tapOut=drop(SITE,item("treetap"));
        require(tapOut.getDamageValue()==4,"tap repaired");
        amount(2,true);
        attack();
        var saved=drop(SITE,item("barrel"));
        require(world.getBlockState(SITE).is(shell.getBlock()),"lost scaffold");
        require(saved.get(DataComponents.CUSTOM_DATA).copyTag().getIntOr("ic2Brew",-1)==3205,
                "wrong packed beer after untapping");
        require(place(saved) && saved.isEmpty(),"remount");
        amount(2,true);
        var hops=new ItemStack(item("hops"),3);
        require(!use(SITE,SOUTH,MAIN_HAND,hops) && hops.getCount()==3,"opened beer changed");
        require(use(SITE,WEST,MAIN_HAND,tapOut),"second tap");
    }

    private void reload() {
        amount(2,true);
        require(world.getBlockState(SITE).getValue(LIT),"saved tap");
        for (int i=1;i>=0;i--) {
            require(use(SITE,WEST,OFF_HAND,new ItemStack(item("empty_mug")))
                    && getOffhandItem().is(item("booze_mug_beer_brew")),"second serving "+i);
            amount(i,i!=0);
        }
        require(!use(SITE,WEST,OFF_HAND,new ItemStack(item("empty_mug"))) && getOffhandItem().is(item("empty_mug")),
                "extra serving");
        attack();
        require(drop(SITE,item("treetap")).getDamageValue()==4,"saved tap wear");
        attack();
        var empty=drop(SITE,item("barrel"));
        require(!empty.has(DataComponents.CUSTOM_DATA) && world.getBlockState(SITE).is(block("wood_scaffold")),
                "saved mount or empty recipe");
        world.setBlockAndUpdate(SITE,block("barrel").defaultBlockState());
        attack();
        drop(SITE,item("barrel"));
        require(world.isEmptyBlock(SITE),"legacy barrel created a free scaffold");
    }

    private void migration() {
        var at=new BlockPos(3,212,4);
        setPos(3.5,212,6.5);
        require(use(at,EAST,MAIN_HAND,new ItemStack(item("empty_mug")))
                && getMainHandItem().is(item("booze_mug_beer_youngster")),"old recipe");
        var data=getMainHandItem().get(DataComponents.CUSTOM_DATA).copyTag();
        require(data.getIntOr("body",-1)==2 && data.getIntOr("alcohol",-1)==3,"old proportions");
        attack(at);
        require(drop(at,item("treetap")).getDamageValue()==0,"old tap");
        attack(at);
        var saved=drop(at,item("barrel"));
        require(saved.get(DataComponents.CUSTOM_DATA).copyTag().getIntOr("ic2Brew",-1)==(3329 | (1<<13)),
                "old barrel lost its stage or remaining litre");
        require(world.isEmptyBlock(at),"old freestanding barrel supplied a free scaffold");
        var old=((Container)world.getBlockEntity(new BlockPos(7,212,4))).getItem(0);
        require(old.is(item("barrel")) && old.getCount()==8,"old empty stack lost items");
    }

    private void chip() {
        var sample=new ItemStack(BuiltInRegistries.ITEM.getOptional(ID).orElseThrow());
        var veto=sample.copy();
        CustomData.update(DataComponents.CUSTOM_DATA,veto,t->t.putBoolean("veto",true));
        var inventory=(Container)world.getBlockEntity(CHIP);
        require(!use(CHIP,NORTH,MAIN_HAND,veto) && !veto.isEmpty() && inventory.isEmpty(),"ignored veto");
        var first=new ItemStack(item("tfbp_chilling"));
        require(use(CHIP,NORTH,MAIN_HAND,first) && first.isEmpty(),"built-in insertion");
        require(use(CHIP,NORTH,OFF_HAND,sample) && !sample.isEmpty() && inventory.isEmpty(),"eject before insert");
        drop(CHIP,item("tfbp_chilling"));
        require(use(CHIP,NORTH,OFF_HAND,sample) && sample.isEmpty() && inventory.getItem(0).getItem() instanceof Sample,
                "offhand third-party insertion");
    }
}
