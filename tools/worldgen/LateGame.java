package ic2test.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import ic2.port.assets.GameData;
import ic2.port.logic.MachineCanner;
import ic2.port.equipment.Hazmat;
import ic2.port.equipment.NuclearExposure;
import ic2.port.materials.Radiation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** A closed inventory. Every requested ingredient must be harvested or processed first. */
final class LateGame extends NaturalProgression {
    private static final String WOOD="dark_oak_planks";
    private final Map<String,Map<String,Long>> ledger=new TreeMap<>();
    private final List<String> crafting=new ArrayList<>(List.of("recipe\tgrid\toutput\tcount\treturns"));
    private final Map<String,Integer> received=new TreeMap<>(), issued=new TreeMap<>();
    private final Map<String,Integer> cursors=new HashMap<>();
    private final Map<String,JsonObject> recipes=new HashMap<>();
    private final Set<BlockPos> extracted=new HashSet<>();
    private final Set<String> preparing=new java.util.LinkedHashSet<>();
    private List<BlockPos> holes;
    private int tapped;
    private boolean nether;
    final LateMachines machines=new LateMachines(this);
    private final LateFacilities facilities=new LateFacilities(this);

    final int radius;
    LateGame(ServerLevel level,int radius) { super(level); this.radius=radius; }

    static String resource(BlockState state) {
        var name=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (name.getNamespace().equals("minecraft")) {
            String kind=name.getPath().replace("deepslate_","");
            switch (kind) {
                case "dirt","diamond_ore","lapis_ore","gold_ore","coal_ore","copper_ore","iron_ore","redstone_ore",
                        "sand","clay","grass_block","wildflowers","poppy","dandelion","orange_tulip" -> { return kind; }
                case "rose_bush","sunflower" -> { if (state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF)==net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER) return kind; }
                case "water","lava" -> { if (state.getFluidState().isSource()) return kind; }
            }
        }
        return sample(state);
    }

    void note(String activity,String name,long count) {
        ledger.computeIfAbsent(activity,key->new TreeMap<>()).merge(name,count,Long::sum);
    }
    private void flush() throws IOException {
        var rows=new ArrayList<String>();
        rows.add("action\tid\tcount");
        ledger.forEach((action,entry)->entry.forEach((id,n)->rows.add(action+"\t"+id+"\t"+n)));
        for (var item: new TreeMap<>(stock).entrySet()) {
            if (!item.getValue().isEmpty()) rows.add("leftover\t"+item.getKey()+"\t"+item.getValue().size());
        }
        Files.write(Path.of("late-ledger.tsv"),rows);
        Files.write(Path.of("late-crafting.tsv"),crafting);
        var warehouse=new ArrayList<String>();
        warehouse.add("id\tdeposits\twithdrawals\tleft\tremaining_durability");
        received.forEach((key,delivered)->{
            int spent=issued.getOrDefault(key,0);
            int durability=stock.get(key).stream().filter(ItemStack::isDamageableItem)
                    .mapToInt(item->item.getMaxDamage()-item.getDamageValue()).sum();
            if (delivered-spent!=count(key)) throw new AssertionError("Stock mismatch "+key);
            warehouse.add(key+"\t"+delivered+"\t"+spent+"\t"+count(key)+"\t"+durability);
        });
        Files.write(Path.of("late-inventory.tsv"),warehouse);
    }
    int issued(String name) { return issued.getOrDefault(name,0); }
    void stage(String text) throws IOException {
        System.out.println("IC2_LATE_STEP "+text);
        flush();
    }

    @Override void run(List<BlockPos> wet) throws IOException {
        holes=wet;
        for (var list:positions.values()) list.sort(Comparator.comparingInt(NaturalProgression::distance));
        holes.sort(Comparator.comparingInt(NaturalProgression::distance));
        try {
            positions.forEach((k,list)->note("available",k,list.size()));
            note("available","wet",wet.size());
            stage("natural terrain");
            facilities.workshop();
            forage();
            machines.install("generator");
            machines.install("batbox");
            machines.install("macerator");
            grind("raw_copper");
            stage("generator, batbox and first copper");
            for (String name:List.of("compressor","extractor","metal_former","canner",
                    "electric_heat_generator","blast_furnace","centrifuge")) {
                machines.install(name);
                stage(name);
            }
            Workshop workshop=Files.exists(Path.of("workshop.scratch")) ? new Workshop(this,facilities) : null;
            if (workshop!=null) workshop.equipment();
            equip(EquipmentSlot.HEAD,"hazmat_helmet");
            equip(EquipmentSlot.CHEST,"hazmat_chestplate");
            equip(EquipmentSlot.LEGS,"hazmat_leggings");
            equip(EquipmentSlot.FEET,"rubber_boots");
            if (!Hazmat.complete(this)) throw new AssertionError("Incomplete radiation protection");
            stage("hazmat");
            facilities.reactor();
            stage("fluid reactor");
            facilities.matter();
            if (workshop!=null) new Iridium(this,facilities).run(Files.exists(Path.of("quantum.scratch")));
            machines.report();
            facilities.fuelReport();
            stage("diamond");
        } finally {
            flush();
        }
    }

    @Override void save(ItemStack stack) {
        if (!stack.isEmpty()) received.merge(id(stack),stack.getCount(),Integer::sum);
        super.save(stack);
    }

    private static String describe(ItemStack item) {
        if (item.isEmpty()) return "-";
        return id(item)+(item.isDamageableItem() ? "@"+item.getDamageValue() : "");
    }

    @Override void recordCraft(String recipe,CraftingInput grid,ItemStack result,List<ItemStack> remainders) {
        var in=new ArrayList<String>();
        var out=new ArrayList<String>();
        for (int slot=0;slot<grid.size();slot++) {
            var item=grid.getItem(slot);
            var remainder=remainders.get(slot);
            in.add(describe(item));
            if (!remainder.isEmpty()) out.add(describe(remainder));
            int max=switch(id(item)) {
                case "ic2:forge_hammer" -> 80;
                case "ic2:cutter" -> 60;
                default -> 0;
            };
            if (max>0) {
                int after=item.getDamageValue()+1;
                if (item.getMaxDamage()!=max || (after==max)!=remainder.isEmpty()
                        || after<max && (!remainder.is(item.getItem()) || remainder.getCount()!=1
                                || remainder.getDamageValue()!=after))
                    throw new AssertionError("Wrong tool remainder for "+recipe);
                note("wear",id(item),1);
                note(after==max?"broken":"craft_return",id(item),1);
            } else if (!remainder.isEmpty()) throw new AssertionError("Unexpected return "+remainder+" in "+recipe);
        }
        crafting.add(recipe+"\t"+String.join(",",in)+"\t"+id(result)+"\t"+result.getCount()+"\t"+String.join(",",out));
    }

    private void equip(EquipmentSlot slot,String key) {
        var item=take("ic2:"+key);
        setItemSlot(slot,item);
        note("equip",id(item),1);
    }

    @Override ItemStack ingredient(String key) {
        // Tapping rubber wears out the tool. An extractor consumes four fresh ones.
        if (full(key).equals("ic2:treetap")) make("ic2:treetap");
        return take(key);
    }

    @Override ItemStack take(String key) {
        String item=full(key);
        if (count(item)==0) {
            if (!preparing.add(item)) throw new AssertionError("Cycle "+preparing+" -> "+item);
            try {
                make(item);
                if (count(item)==0) throw new AssertionError("Could not produce "+item+" from "+preparing);
            } catch (RuntimeException | AssertionError e) {
                System.out.println("IC2_LATE_DEMAND "+preparing);
                throw e;
            } finally {
                preparing.remove(item);
            }
        }
        var stack=super.take(item);
        issued.merge(item,1,Integer::sum);
        if (item.startsWith("ic2:") && NuclearExposure.of(item.substring(4))!=null) {
            stack.getItem().inventoryTick(stack,level,this,EquipmentSlot.MAINHAND);
            if (!Hazmat.complete(this) || hasEffect(Radiation.effect())) throw new AssertionError("Radiation from "+item);
            note("protected",item,1);
        }
        return stack;
    }

    ItemStack batch(String ingredient,int amount) {
        var first=take(ingredient);
        for (int i=1;i<amount;i++) {
            var next=take(ingredient);
            if (!ItemStack.isSameItemSameComponents(first,next)) throw new AssertionError("Cannot combine "+ingredient);
            first.grow(1);
        }
        return first;
    }

    private void make(String key) {
        switch (key) {
            case "minecraft:dark_oak_log","minecraft:oak_log","minecraft:dirt","minecraft:gravel","minecraft:sand",
                    "minecraft:poppy","minecraft:dandelion","minecraft:orange_tulip","minecraft:rose_bush","minecraft:sunflower","minecraft:wildflowers" -> gather(key.substring(10),"");
            case "minecraft:clay_ball" -> gather("clay","");
            case "minecraft:flint" -> {
                while (count(key)==0) gather("gravel","");
            }
            case "minecraft:cobblestone" -> gather("stone","wooden_pickaxe");
            case "minecraft:coal" -> gather("coal_ore","stone_pickaxe");
            case "minecraft:raw_iron" -> gather("iron_ore","stone_pickaxe");
            case "minecraft:raw_copper" -> gather("copper_ore","stone_pickaxe");
            case "minecraft:raw_gold" -> gather("gold_ore","iron_pickaxe");
            case "minecraft:diamond" -> gather("diamond_ore","iron_pickaxe");
            case "minecraft:lapis_lazuli" -> gather("lapis_ore","iron_pickaxe");
            case "minecraft:redstone" -> gather("redstone_ore","iron_pickaxe");
            case "minecraft:obsidian" -> obsidian();
            case "ic2:tin_ore","ic2:lead_ore" -> gather(key.substring(4),"stone_pickaxe");
            case "ic2:uranium_ore" -> gather("uranium_ore","iron_pickaxe");
            case "minecraft:gunpowder" -> loot(EntityTypes.CREEPER,"gunpowder");
            case "minecraft:string" -> loot(EntityTypes.SPIDER,"string");
            case "minecraft:bone" -> loot(EntityTypes.SKELETON,"bone");
            case "minecraft:bone_meal" -> craft(1,key,"1","bone");
            case "minecraft:white_wool" -> craft(1,key,"11 11","string");
            case "minecraft:red_dye" -> craft(1,key,"1",has("rose_bush")?"rose_bush":"poppy");
            case "minecraft:yellow_dye" -> craft(1,key,"1",has("sunflower")?"sunflower":has("wildflowers")?"wildflowers":"dandelion");
            case "minecraft:orange_dye" -> {
                if (has("orange_tulip")) craft(1,key,"1","orange_tulip");
                else craft(1,key,"12","red_dye","yellow_dye");
            }
            case "minecraft:glowstone_dust" -> glowstone();
            case "ic2:resin" -> tap();
            case "minecraft:water_bucket" -> liquid("water");
            case "minecraft:lava_bucket" -> liquid("lava");
            case "minecraft:dark_oak_planks" -> craft(1,key,"1","dark_oak_log");
            case "minecraft:oak_planks" -> craft(1,key,"1","oak_log");
            case "minecraft:oak_trapdoor" -> craft(1,key,"111111","oak_planks");
            case "minecraft:crafting_table" -> craft(1,key,"11 11",WOOD);
            case "minecraft:chest" -> craft(1,key,"1111 1111",WOOD);
            case "minecraft:stick" -> craft(1,key,"1  1",WOOD);
            case "minecraft:wooden_pickaxe" -> craft(1,key,"111 2  2 ",WOOD,"stick");
            case "minecraft:stone_pickaxe" -> craft(1,key,"111 2  2 ","cobblestone","stick");
            case "minecraft:iron_pickaxe" -> craft(1,key,"111 2  2 ","iron_ingot","stick");
            case "minecraft:diamond_pickaxe" -> craft(1,key,"111 2  2 ","diamond","stick");
            case "minecraft:flint_and_steel" -> craft(1,key,"12","flint","iron_ingot");
            case "minecraft:furnace" -> craft(1,key,"1111 1111","cobblestone");
            case "minecraft:bucket" -> craft(1,key,"1 1 1 ","iron_ingot");
            case "minecraft:glass_pane" -> craft(1,key,"111111","glass");
            case "minecraft:iron_bars" -> craft(1,key,"111111","iron_ingot");
            case "minecraft:redstone_block" -> craft(1,key,"111111111","redstone");
            case "minecraft:clay" -> craft(1,key,"11 11","clay_ball");
            case "minecraft:stone" -> fire("cobblestone");
            case "minecraft:glass" -> fire("sand");
            case "minecraft:iron_ingot" -> fire(machines.installed("macerator")?"ic2:crushed_iron":"raw_iron");
            case "minecraft:copper_ingot" -> fire(machines.installed("macerator")?"ic2:crushed_copper":"raw_copper");
            case "minecraft:gold_ingot" -> fire(machines.installed("macerator")?"ic2:crushed_gold":"raw_gold");
            case "ic2:tin_ingot" -> fire(machines.installed("macerator")?"ic2:crushed_tin":"ic2:tin_ore");
            case "ic2:bronze_ingot" -> fire("ic2:bronze_dust");
            case "ic2:lead_ingot" -> fire("ic2:crushed_lead");
            case "ic2:crystal_memory" -> fire("ic2:raw_crystal_memory");
            case "ic2:rubber" -> {
                if (machines.installed("extractor")) process("extractor","ic2:resin");
                else fire("ic2:resin");
            }
            case "ic2:scrap" -> {
                for (int i=0;i<512 && count(key)==0;i++) process("recycler","cobblestone");
            }
            case "ic2:copper_dust" -> grind("ic2:crushed_copper");
            case "ic2:tin_dust" -> grind("ic2:crushed_tin");
            case "ic2:purified_copper" -> machines.process("ore_washing_plant",0,"ic2:crushed_copper",1,"water_bucket");
            case "ic2:purified_tin" -> machines.process("ore_washing_plant",0,"ic2:crushed_tin",1,"water_bucket");
            case "ic2:lapis_plate" -> process("compressor","ic2:lapis_dust");
            case "ic2:coal_dust" -> grind("coal");
            case "ic2:lapis_dust" -> grind("lapis_lazuli");
            case "ic2:diamond_dust" -> grind("diamond");
            case "ic2:obsidian_dust" -> grind("obsidian");
            case "ic2:clay_dust" -> grind("clay");
            case "ic2:lead_dust" -> grind("ic2:crushed_lead");
            case "ic2:crushed_tin","ic2:crushed_uranium","ic2:crushed_lead" -> grind("ic2:"+key.substring(12)+"_ore");
            case "ic2:crushed_copper" -> grind("raw_copper");
            case "ic2:crushed_gold" -> grind("raw_gold");
            case "ic2:crushed_iron" -> grind("raw_iron");
            case "ic2:iron_fence" -> process("metal_former","ic2:iron_casing");
            case "ic2:fuel_rod" -> process("metal_former","ic2:iron_plate");
            case "ic2:steel_ingot" -> process("blast_furnace","iron_ingot");
            case "ic2:steel_plate" -> machines.process("metal_former",1,"ic2:steel_ingot",1,"");
            case "ic2:air_cell" -> process("compressor","ic2:fluid_cell");
            case "ic2:alloy" -> process("compressor","ic2:alloy_ingot");
            case "ic2:carbon_plate" -> process("compressor","ic2:carbon_mesh");
            case "ic2:energy_crystal" -> machines.process("compressor",0,"ic2:energium_dust",9,"");
            case "ic2:dense_lead_plate" -> machines.process("compressor",0,"ic2:lead_plate",9,"");
            case "ic2:sulfur_dust" -> process("extractor","gunpowder");
            case "ic2:small_silver_dust" -> process("centrifuge","ic2:crushed_gold");
            case "ic2:stone_dust" -> process("centrifuge","cobblestone");
            case "ic2:tiny_uranium_235","ic2:uranium_238" -> process("centrifuge","ic2:crushed_uranium");
            case "ic2:silicon_dioxide_dust" -> machines.process("centrifuge",0,"ic2:clay_dust",4,"");
            case "ic2:uranium_fuel_rod" -> machines.process("canner",0,"ic2:uranium_pellet",1,"ic2:fuel_rod");
            case "ic2:coolant_cell" -> machines.enrich("ic2:lapis_dust",8,"ic2:fluid_cell");
            case "ic2:reinforced_stone" -> facilities.stone();
            default -> {
                if (!key.startsWith("ic2:")) throw new AssertionError("No supply "+key);
                ic2(key.substring(4));
            }
        }
    }

    private void grind(String input) { process("macerator",input); }
    private void process(String machine,String input) { machines.process(machine,0,input,1,""); }

    private void fire(String source) { facilities.fire(take(source)); }

    private void ic2(String path) {
        String file=path.equals("bronze_dust") ? "bronze_dust_2" : path;
        var json=recipes.computeIfAbsent(file,name -> {
            for (var category:List.of("","reactor/","progression/")) {
                try (var stream=GameData.current().open("data/ic2/recipe/"+category+name+".json")) {
                    if (stream!=null)
                        return JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8)).getAsJsonObject();
                } catch (IOException ex) { throw new IllegalStateException(ex); }
            }
            throw new AssertionError("Missing recipe "+name);
        });
        StringBuilder pattern=new StringBuilder();
        var args=new ArrayList<String>();
        if (json.has("pattern")) {
            for (var row:json.getAsJsonArray("pattern")) {
                var letters=row.getAsString();
                for (char letter:letters.toCharArray()) {
                    if (letter==' ') pattern.append(' ');
                    else {
                        args.add(json.getAsJsonObject("key").get(Character.toString(letter)).getAsString());
                        pattern.append(args.size());
                    }
                }
                while (pattern.length()%3!=0) pattern.append(' ');
            }
        } else {
            for (var i:json.getAsJsonArray("ingredients")) {
                args.add(i.isJsonArray()?i.getAsJsonArray().get(1).getAsString():i.getAsString());
                pattern.append(args.size());
            }
        }
        args.replaceAll(this::representative);
        args.replaceAll(name -> switch (name) {
            case "#ic2:recipe_input/stone" -> "stone";
            case "#ic2:recipe_input/sand" -> "sand";
            case "#ic2:recipe_input/dirt" -> "dirt";
            case "#ic2:recipe_input/diamond" -> "diamond";
            case "#minecraft:planks" -> WOOD;
            case "#minecraft:wool" -> "white_wool";
            case "#ic2:recipe_circuits/basic" -> "ic2:circuit";
            case "#ic2:recipe_circuits/advanced" -> "ic2:advanced_circuit";
            default -> name;
        });
        craft(1,"ic2:"+path,pattern.toString(),args.toArray(String[]::new));
    }

    private String representative(String name) {
        if (!name.startsWith("#ic2:recipe_ore/")) return name;
        try (var stream=MachineCanner.class.getResourceAsStream("/data/ic2/tags/item/"+name.substring(5)+".json")) {
            var values=JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonArray("values");
            // Prefer crushed ore in mixed bronze recipes. Other slots use the IC2/vanilla fallback.
            return values.get(name.contains("/blend_")?1:0).getAsString();
        } catch (IOException ex) { throw new IllegalStateException(ex); }
    }

    private int found(String id) { return positions.getOrDefault(id,List.of()).size(); }
    private boolean sufficientDyes() {
        int red=found("rose_bush")*2+found("poppy");
        int yellow=found("sunflower")*2+found("dandelion")+found("wildflowers");
        // The quantum helmet consumes an additional freshly crafted hazmat helmet.
        int required=Files.exists(Path.of("quantum.scratch"))?5:4;
        return 2*Math.min(red,yellow)+found("orange_tulip")>=required;
    }

    // When flowers are sparse below the dark oak canopy use actual bone meal on grass.
    private void forage() {
        if (sufficientDyes()) return;
        var flowers=new HashSet<BlockPos>();
        for (String kind:List.of("poppy","dandelion","wildflowers","orange_tulip","rose_bush","sunflower"))
            flowers.addAll(positions.getOrDefault(kind,List.of()));
        int attempts=0;
        for (var pos:positions.getOrDefault("grass_block",List.of())) {
            if (pos.getY()<60 || !level.isEmptyBlock(pos.above())) continue;
            var meal=take("bone_meal");
            if (!BoneMealItem.growCrop(meal,level,pos)) {
                save(meal);
                continue;
            }
            if (!meal.isEmpty()) throw new AssertionError("Bone meal not consumed");
            note("actions","bone_meal",1);
            for (var around:BlockPos.betweenClosed(pos.offset(-5,0,-5),pos.offset(5,4,5))) {
                var state=level.getBlockState(around);
                if (!state.is(Blocks.POPPY) && !state.is(Blocks.DANDELION) && !state.is(Blocks.ROSE_BUSH)
                        && !state.is(Blocks.ORANGE_TULIP) && !state.is(Blocks.SUNFLOWER)
                        && !state.is(Blocks.WILDFLOWERS)) continue;
                var name=resource(state);
                if (name!=null && flowers.add(around.immutable())) {
                    observe(name,around.getX(),around.getY(),around.getZ());
                    note("extra_flowers",name,1);
                }
            }
            if (sufficientDyes()) return;
            if (++attempts>=64) break;
        }
        throw new AssertionError("Insufficient flowers for hazmat dye");
    }

    private boolean has(String resource) {
        return positions.getOrDefault(resource,List.of()).size()>cursors.getOrDefault(resource,0);
    }

    private BlockPos next(String resource) {
        var positionsHere=positions.getOrDefault(resource,List.of());
        int index=cursors.merge(resource,1,Integer::sum)-1;
        if (index>=positionsHere.size()) throw new AssertionError("Exhausted "+resource+" after "+index);
        var pos=positionsHere.get(index);
        if (!resource.equals("glowstone") && !extracted.add(pos)) throw new AssertionError("Double harvest "+pos);
        return pos;
    }
    private void gather(String kind,String tool) {
        harvest(next(kind),tool);
    }

    void harvest(BlockPos pos,String tool) {
        var stack=tool.isEmpty()?ItemStack.EMPTY:take(tool);
        level.getChunkAt(pos);
        var state=level.getBlockState(pos);
        if (state.requiresCorrectToolForDrops() && !stack.isCorrectToolForDrops(state))
            throw new AssertionError(stack+" cannot mine "+state);
        var products=Block.getDrops(state,level,pos,null,this,stack);
        if (products.isEmpty()) throw new AssertionError("Empty harvest "+state+" with "+stack);
        note("blocks",BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(),1);
        for (var product:products) {
            note(extracted.contains(pos) ? "harvest" : "recovered",id(product),product.getCount());
            save(product);
        }
        if (!stack.isEmpty()) {
            note("wear",id(stack),1);
            int damage=stack.getDamageValue()+1;
            if (damage<stack.getMaxDamage()) {
                stack.setDamageValue(damage);
                save(stack);
            } else note("broken",full(tool),1);
        }
    }
    private void liquid(String fluid) {
        var bucket=take("bucket");
        if (!bucket.is(Items.BUCKET)) throw new AssertionError("Wrong bucket");
        var pos=next(fluid);
        level.getChunkAt(pos);
        var state=level.getBlockState(pos);
        var result=((BucketPickup)state.getBlock()).pickupBlock(this,level,pos,state);
        if (!id(result).equals("minecraft:"+fluid+"_bucket")) throw new AssertionError("Dry source "+pos);
        note("harvest",fluid+"_mB",1000);
        save(result);
    }
    private void pour(BlockPos pos,String name) {
        var bucket=take(name+"_bucket");
        var hit=new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false);
        if (!((BucketItem)bucket.getItem()).emptyContents(this,level,pos,hit)) throw new AssertionError("Cannot pour "+name);
        save(BucketItem.getEmptySuccessItem(bucket,this));
    }
    private void obsidian() {
        var pos=new BlockPos(5,185,2);
        level.getChunkAt(pos);
        if (level.isEmptyBlock(pos.above())) pour(pos.above(),"water");
        pour(pos,"lava");
        var state=level.getBlockState(pos);
        if (!state.is(Blocks.OBSIDIAN)) throw new AssertionError("No obsidian: "+state);
        harvest(pos,"diamond_pickaxe");
        level.removeBlock(pos,false);
    }
    private void loot(EntityType<? extends LivingEntity> type,String target) {
        var table=level.getServer().reloadableRegistries().getLootTable(type.getDefaultLootTable().orElseThrow());
        for (int i=0;i<100 && count(target)==0;i++) {
            var subject=type.create(level,EntitySpawnReason.NATURAL);
            var input=new LootParams.Builder(level)
                    .withParameter(LootContextParams.THIS_ENTITY,subject)
                    .withParameter(LootContextParams.ORIGIN,subject.position())
                    .withParameter(LootContextParams.DAMAGE_SOURCE,damageSources().playerAttack(this))
                    .create(LootContextParamSets.ENTITY);
            note("loot_roll",BuiltInRegistries.ENTITY_TYPE.getKey(type).toString(),1);
            for (var item:table.getRandomItems(input)) {
                note("harvest",id(item),item.getCount());
                save(item);
            }
        }
    }
    private void glowstone() {
        var dimension=level.getServer().getLevel(Level.NETHER);
        if (!nether) {
            facilities.portal();
            var blocks=positions.computeIfAbsent("glowstone",k->new ArrayList<>());
            for (int r=0; r<=6 && blocks.size()<192; r++) {
                for (int x=-r;x<=r;x++) for (int z=-r;z<=r;z++) {
                    if (Math.max(Math.abs(x),Math.abs(z))!=r) continue;
                    var chunk=dimension.getChunk(x,z);
                    for (int y=0; y<128; y++) for (int i=0;i<256;i++) {
                        var pos=new BlockPos(x*16+(i&15),y,z*16+(i>>>4));
                        if (chunk.getBlockState(pos).is(Blocks.GLOWSTONE)) blocks.add(pos);
                    }
                }
            }
            note("available","glowstone",blocks.size());
            nether=true;
        }
        var pos=next("glowstone");
        var state=dimension.getBlockState(pos);
        for (var product:Block.getDrops(state,dimension,pos,null,null,ItemStack.EMPTY)) {
            note("harvest",id(product),product.getCount());
            save(product);
        }
        note("blocks","glowstone",1);
    }
    ItemStack use(ItemStack item,BlockPos pos,Direction side) {
        int before=item.getDamageValue();
        String key=id(item);
        setItemInHand(InteractionHand.MAIN_HAND,item);
        setPos(Vec3.atCenterOf(pos.relative(side)));
        var hit=new BlockHitResult(Vec3.atCenterOf(pos),side,pos,false);
        if (!item.useOn(new UseOnContext(this,InteractionHand.MAIN_HAND,hit)).consumesAction())
            throw new AssertionError("Cannot use "+item+" on "+level.getBlockState(pos)+" with "+side);
        var result=getItemInHand(InteractionHand.MAIN_HAND);
        if (key.equals("ic2:treetap") || key.equals("minecraft:flint_and_steel")) {
            // FlintAndSteelItem charges the fire-placement branch only for ServerPlayer.
            // This detached survival Player still pays the same one use.
            if (key.equals("minecraft:flint_and_steel") && result.getDamageValue()==before)
                result.hurtAndBreak(1,this,InteractionHand.MAIN_HAND);
            note("wear",key,1);
            if (result.isEmpty()) note("broken",key,1);
            else if (!id(result).equals(key) || result.getDamageValue()!=before+1)
                throw new AssertionError("Tool wear "+result);
        }
        return result;
    }

    private void tap() {
        if (holes.isEmpty()) throw new AssertionError("No natural holes");
        var pos=holes.get(tapped++%holes.size());
        var tool=take("ic2:treetap");
        level.getChunkAt(pos);
        for (int i=0;i<256;i++) {
            var state=level.getBlockState(pos);
            if (state.toString().contains("resin=2")) break;
            state.randomTick(level,pos,level.getRandom());
            note("ticks","rubber_regrowth",1);
        }
        var side=level.getBlockState(pos).getValue(BlockStateProperties.HORIZONTAL_FACING);
        save(use(tool,pos,side));
        int drops=0;
        for (var entity:level.getEntitiesOfClass(ItemEntity.class,new AABB(pos).inflate(2))) {
            if (!id(entity.getItem()).equals("ic2:resin")) continue;
            drops+=entity.getItem().getCount();
            save(entity.getItem().copy());
            entity.discard();
        }
        if (drops<1 || drops>3) throw new AssertionError("Bad tap "+drops);
        note("harvest","resin",drops);
        note("actions","treetap",1);
    }
}
