package ic2test.world;

import com.mojang.authlib.GameProfile;
import ic2.port.logic.Machine;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A resource and recipe audit, not a pathfinding bot. Evaluate actual server loot on distinct
 * natural block positions. No starter tools, creative inventory, loot commands or injected inputs.
 */
class NaturalProgression extends Player {
    final ServerLevel level;
    final Map<String,List<ItemStack>> stock=new HashMap<>();
    private final Set<BlockPos> harvested=new HashSet<>();
    final List<String> report=new ArrayList<>(List.of("action\tinput\tblocks\tresult\tcount"));
    private final List<String> sources=new ArrayList<>(List.of("block\tcount\tmin_y\tmax_y\tmax_horizontal_radius"));
    final Map<String,List<BlockPos>> positions=new HashMap<>();

    NaturalProgression(ServerLevel level) {
        super(level,new GameProfile(UUID.randomUUID(),"Prospector"));
        this.level=level;
    }
    @Override public GameType gameMode() { return GameType.SURVIVAL; }

    static String sample(BlockState state) {
        var name=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String kind=name.getPath();
        if (name.getNamespace().equals("ic2")) {
            return switch (kind) {
                case "rubber_leaves", "tin_ore", "lead_ore", "uranium_ore" -> kind;
                default -> null;
            };
        }
        if (!name.getNamespace().equals("minecraft")) return null;
        if (kind.endsWith("_log")) return kind;
        return switch (kind) {
            case "gravel", "stone", "coal_ore", "iron_ore", "copper_ore", "redstone_ore" -> kind;
            default -> null;
        };
    }

    void observe(String kind, int x, int y, int z) {
        if (kind.equals("stone") && (Math.abs(x)>16 || Math.abs(z)>16 || y<12)) return;
        positions.computeIfAbsent(kind,unused->new ArrayList<>()).add(new BlockPos(x,y,z));
    }

    static String id(ItemStack stack) { return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(); }
    static String full(String key) { return key.contains(":") ? key : "minecraft:"+key; }

    void save(ItemStack stack) {
        if (stack.isEmpty()) return;
        var items=stock.computeIfAbsent(id(stack),unused->new ArrayList<>());
        while (!stack.isEmpty()) items.add(stack.split(1));
    }
    int count(String key) { return stock.getOrDefault(full(key),List.of()).size(); }
    ItemStack take(String key) {
        if (count(key)<1) throw new AssertionError("Missing "+key+" after "+report.getLast());
        return stock.get(full(key)).removeLast();
    }

    private List<ItemStack> drops(BlockPos pos,ItemStack tool) {
        if (!harvested.add(pos)) throw new AssertionError("Duplicate harvest "+pos);
        level.getChunkAt(pos);
        var state=level.getBlockState(pos);
        if (state.requiresCorrectToolForDrops() && !tool.isCorrectToolForDrops(state))
            throw new AssertionError(tool+" cannot mine "+state);
        var drops=Block.getDrops(state,level,pos,null,this,tool);
        if (!tool.isEmpty()) {
            int damage=tool.getDamageValue()+1;
            if (damage>=tool.getMaxDamage()) throw new AssertionError("Exhausted "+tool);
            tool.setDamageValue(damage);
        }
        return drops;
    }

    private void collect(String kind,String product,int goal,String toolName) {
        var tool=toolName.isEmpty()?ItemStack.EMPTY:take(toolName);
        int before=count(product), blocks=0, reach=0, low=Integer.MAX_VALUE, high=Integer.MIN_VALUE;
        for (var pos:positions.getOrDefault(kind,List.of())) {
            if (count(product)>=goal) break;
            for (var drop:drops(pos,tool)) save(drop.copy());
            blocks++;
            reach=Math.max(reach,distance(pos));
            low=Math.min(low,pos.getY());
            high=Math.max(high,pos.getY());
        }
        save(tool);
        if (count(product)<goal)
            throw new AssertionError("Only "+count(product)+" "+product+" from "+blocks+" "+kind);
        report.add("loot\t"+kind+"\t"+blocks+"\t"+product+"\t"+(count(product)-before));
        sources.add(kind+"\t"+blocks+"\t"+low+"\t"+high+"\t"+reach);
    }

    void recordCraft(String recipe,CraftingInput grid,ItemStack result,List<ItemStack> remainders) {}

    ItemStack ingredient(String key) { return take(key); }

    void craft(int times,String result,String pattern,String... inputs) {
        int produced=0;
        for (int repeat=0; repeat<times; repeat++) {
            var grid=new ArrayList<ItemStack>();
            for (char c:pattern.toCharArray()) grid.add(c==' ' ? ItemStack.EMPTY : ingredient(inputs[c-'1']));
            while (grid.size()<9) grid.add(ItemStack.EMPTY);
            var input=CraftingInput.of(3,3,grid);
            var holder=level.recipeAccess().getRecipeFor(RecipeType.CRAFTING,input,level)
                    .orElseThrow(()->new AssertionError("No recipe "+result+" from "+grid));
            var recipe=holder.value();
            var out=recipe.assemble(input);
            if (!id(out).equals(full(result))) throw new AssertionError(grid+" made "+out+" instead of "+result);
            produced+=out.getCount();
            var remaining=recipe.getRemainingItems(input);
            recordCraft(holder.id().identifier().toString(),input,out,remaining);
            save(out);
            for (var remainder:remaining) save(remainder.copy());
        }
        report.add("craft\t"+String.join(",",inputs)+"\t"+times+"\t"+result+"\t"+produced);
    }

    private void smelt(int amount,String source,String target) {
        // A dedicated batch in a vanilla furnace: 200 ticks per item, eight items per coal.
        if (count("furnace")==0) throw new AssertionError("No furnace");
        for (int i=0;i<amount;i++) {
            if (i%8==0) take("coal");
            var input=new SingleRecipeInput(take(source));
            var out=level.recipeAccess().getRecipeFor(RecipeType.SMELTING,input,level).orElseThrow().value().assemble(input);
            if (!id(out).equals(full(target))) throw new AssertionError("Unexpected smelting output "+out);
            save(out);
        }
        report.add("smelt\t"+source+"\t"+amount+"\t"+target+"\t"+amount);
    }

    private void tap(List<BlockPos> wet) {
        var tap=take("ic2:treetap");
        setItemInHand(InteractionHand.MAIN_HAND,tap);
        if (wet.isEmpty()) throw new AssertionError("No resin holes");
        int ticks=0,uses=0;
        while (count("ic2:resin")<11 && uses<11) {
            var pos=wet.get(uses%wet.size());
            level.getChunkAt(pos);
            // Exhaust all observed holes before advancing only natural dry-hole random ticks.
            if (uses>=wet.size()) {
                for (int i=0; i<256; i++) {
                    var state=level.getBlockState(pos);
                    if (state.toString().contains("resin=2")) break;
                    if (!state.isRandomlyTicking()) throw new AssertionError("Inactive dry hole "+state);
                    state.randomTick(level,pos,level.getRandom());
                    ticks++;
                }
            }
            if (!level.getBlockState(pos).toString().contains("resin=2"))
                throw new AssertionError("Dry hole did not replenish "+pos);
            uses++;
            var side=level.getBlockState(pos).getValue(BlockStateProperties.HORIZONTAL_FACING);
            setPos(Vec3.atCenterOf(pos.relative(side)));
            var hit=new BlockHitResult(Vec3.atCenterOf(pos),side,pos,false);
            if (!tap.useOn(new UseOnContext(this,InteractionHand.MAIN_HAND,hit)).consumesAction()
                    || !level.getBlockState(pos).toString().contains("resin=1"))
                throw new AssertionError("Unusable natural resin hole "+pos);
            int before=count("ic2:resin");
            for (var entity:level.getEntitiesOfClass(ItemEntity.class,new AABB(pos).inflate(2))) {
                if (!id(entity.getItem()).equals("ic2:resin")) continue;
                save(entity.getItem().copy());
                entity.discard();
            }
            int delta=count("ic2:resin")-before;
            if (delta<1 || delta>3) throw new AssertionError("Natural tap dropped "+delta+" resin");
        }
        report.add("tap\twet_holes\t"+tap.getDamageValue()+"\tic2:resin\t"+count("ic2:resin"));
        report.add("regrowth\tdry_random_ticks\t"+ticks+"\trefills\t"+Math.max(0,uses-wet.size()));
        if (count("ic2:resin")<11 || tap.getDamageValue()!=uses || uses<4)
            throw new AssertionError("Insufficient resin "+count("ic2:resin"));
    }

    void run(List<BlockPos> wet) throws IOException {
        for (var list:positions.values()) list.sort(Comparator.comparingInt(NaturalProgression::distance));
        wet.sort(Comparator.comparingInt(NaturalProgression::distance));
        var log=positions.entrySet().stream().filter(e->e.getKey().endsWith("_log"))
                .max(Comparator.comparingInt(e->e.getValue().size())).orElseThrow().getKey();
        String planks=log.replace("_log","_planks");
        collect(log,log,8,"");
        craft(8,planks,"1",log);
        craft(1,"crafting_table","11 11",planks);
        craft(2,"stick","1  1",planks);
        craft(1,"wooden_pickaxe","111 2  2 ",planks,"stick");
        collect("stone","cobblestone",29,"wooden_pickaxe");
        craft(1,"stone_pickaxe","111 2  2 ","cobblestone","stick");
        craft(3,"furnace","1111 1111","cobblestone");
        collect("coal_ore","coal",10,"stone_pickaxe");
        collect("iron_ore","raw_iron",30,"stone_pickaxe");
        collect("copper_ore","raw_copper",4,"stone_pickaxe");
        collect("tin_ore","ic2:tin_ore",10,"stone_pickaxe");
        collect("lead_ore","ic2:lead_ore",1,"stone_pickaxe");
        smelt(30,"raw_iron","iron_ingot");
        craft(1,"iron_pickaxe","111 2  2 ","iron_ingot","stick");
        collect("redstone_ore","redstone",10,"iron_pickaxe");
        collect("uranium_ore","ic2:uranium_ore",1,"iron_pickaxe");
        collect("gravel","flint",3,"");
        craft(1,"ic2:treetap"," 1 1111  ",planks);
        tap(wet);
        smelt(11,"ic2:resin","ic2:rubber");
        smelt(10,"ic2:tin_ore","ic2:tin_ingot");
        smelt(3,"raw_copper","copper_ingot");
        craft(1,"ic2:forge_hammer","11 12211 ","iron_ingot","stick");
        craft(20,"ic2:iron_plate","12","iron_ingot","ic2:forge_hammer");
        craft(10,"ic2:tin_plate","12","ic2:tin_ingot","ic2:forge_hammer");
        craft(3,"ic2:copper_plate","12","copper_ingot","ic2:forge_hammer");
        craft(1,"ic2:cutter","1 1 1 2 2","ic2:iron_plate","iron_ingot");
        craft(8,"ic2:tin_casing","12","ic2:tin_plate","ic2:forge_hammer");
        craft(2,"ic2:tin_cable","12","ic2:tin_plate","ic2:cutter");
        craft(3,"ic2:copper_cable","12","ic2:copper_plate","ic2:cutter");
        craft(6,"ic2:insulated_copper_cable","12","ic2:copper_cable","ic2:rubber");
        craft(5,"ic2:insulated_tin_cable","12","ic2:tin_cable","ic2:rubber");
        craft(4,"ic2:re_battery"," 1 232232","ic2:insulated_tin_cable","ic2:tin_casing","redstone");
        craft(1,"ic2:batbox","121333111",planks,"ic2:insulated_tin_cable","ic2:re_battery");
        craft(2,"ic2:machine","1111 1111","ic2:iron_plate");
        craft(1,"ic2:generator","1  2  3  ","ic2:re_battery","ic2:machine","furnace");
        craft(1,"ic2:circuit","111232111","ic2:insulated_copper_cable","redstone","ic2:iron_plate");
        craft(1,"ic2:macerator","111232 4 ","flint","cobblestone","ic2:machine","ic2:circuit");
        grind();
        var leaves=positions.get("rubber_leaves");
        for (var leaf:leaves) for (var drop:drops(leaf,ItemStack.EMPTY)) save(drop.copy());
        if (count("ic2:rubber_sapling")<1) throw new AssertionError("No rubber saplings");
        report.add("loot\tic2:rubber_leaves\t"+leaves.size()+"\tic2:rubber_sapling\t"+count("ic2:rubber_sapling"));
        Files.write(Path.of("supplies.tsv"),report);
        Files.write(Path.of("sources.tsv"),sources);
    }

    static int distance(BlockPos p) { return Math.max(Math.abs(p.getX()),Math.abs(p.getZ())); }

    private void grind() {
        var gen=new Machine(id(take("ic2:generator")).substring(4));
        var box=new Machine(id(take("ic2:batbox")).substring(4));
        var mill=new Machine(id(take("ic2:macerator")).substring(4));
        var fuel=new Slots(take("coal"));
        var battery=new Slots(ItemStack.EMPTY);
        var ore=new Slots(take("raw_copper"));
        for (int tick=1; tick<=440; tick++) {
            gen.tick(fuel);
            box.tick(battery);
            mill.tick(ore);
            if (tick>=3) {
                box.transferTo(mill,32);
                gen.transferTo(box,32);
            }
        }
        if (!ore.item(1).equals("ic2:crushed_copper") || ore.count(1)!=2 || ore.count(0)!=0 || fuel.count(0)!=0)
            throw new AssertionError("First processing line failed "+ore.item(1));
        report.add("machine\traw_copper\t1\tic2:crushed_copper\t2");
    }

    private static final class Slots implements Machine.Slots {
        private final String[] ids=new String[11];
        private final int[] counts=new int[11];
        Slots(ItemStack stack) { set(0,id(stack),stack.getCount()); }
        public int count(int slot) { return counts[slot]; }
        public String item(int slot) { return counts[slot]==0 ? "minecraft:air" : ids[slot]; }
        public void set(int slot,String key,int count) { ids[slot]=key; counts[slot]=count; }
    }
}
