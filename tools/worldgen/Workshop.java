package ic2test.world;

import ic2.port.EnergyNetwork;
import ic2.port.energy.EnergizedItem;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import static ic2test.world.NaturalProgression.id;

/** Optional continuation. All materials and fuels come from LateGame's closed stock. */
final class Workshop {
    private final LateGame game;
    private final ServerLevel level;
    private final LateFacilities site;

    Workshop(LateGame game,LateFacilities site) {
        this.game=game;
        this.level=game.level;
        this.site=site;
    }

    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    void equipment() throws IOException {
        alloys();
        game.stage("copper, tin, bronze");
        bronze();
        game.stage("bronze armor and tools");
        wires();
        game.stage("physical generator-cable-batbox-cable-macerator");
        for (var name:List.of("diamond_drill","chainsaw","electric_wrench","electric_treetap","electric_hoe",
                "mining_laser","nano_saber","wind_meter","obscurator","advanced_scanner","meter",
                "nano_helmet","nano_chestplate","nano_leggings","nano_boots")) {
            var item=game.take("ic2:"+name);
            int charge=EnergizedItem.charge(item);
            if (name.equals("diamond_drill")) check(charge>0,"Drill lost its charge during assembly");
            else check(charge==0,"Free charge from crafting "+item);
            game.note("workshop",id(item),1);
            game.save(item);
        }
        game.stage("equipment");
    }

    private void alloys() {
        game.machines.install("ore_washing_plant");
        int dust=game.count("ic2:bronze_dust");
        for (String tin:List.of("ic2:tin_dust","ic2:purified_tin","ic2:crushed_tin"))
            game.craft(1,"ic2:bronze_dust","1234",tin,"ic2:copper_dust","ic2:crushed_copper","ic2:purified_copper");
        check(game.count("ic2:bronze_dust")==dust+12,"Mixed bronze output");
        int wire=game.count("ic2:copper_cable");
        game.craft(1,"ic2:copper_plate","12","copper_ingot","ic2:forge_hammer");
        game.craft(1,"ic2:copper_cable","12","ic2:copper_plate","ic2:cutter");
        check(game.count("ic2:copper_cable")==wire+2,"Hand-cut copper");
        game.machines.process("metal_former",1,"copper_ingot",1,"");
        game.machines.process("metal_former",2,"ic2:copper_plate",1,"");
        check(game.count("ic2:copper_cable")==wire+4,"Machine-cut copper");
        game.machines.process("metal_former",0,"copper_ingot",1,"");
        check(game.count("ic2:copper_cable")==wire+7,"Extruded copper");
    }

    private void bronze() {
        var repair=game.take("ic2:bronze_ingot");
        var copper=game.take("copper_ingot");
        int cost=game.issued("ic2:bronze_ingot");
        var armor=Map.of("helmet",EquipmentSlot.HEAD,"chestplate",EquipmentSlot.CHEST,
                "leggings",EquipmentSlot.LEGS,"boots",EquipmentSlot.FEET);
        var durability=Map.of("helmet",165,"chestplate",240,"leggings",225,"boots",195);
        var protection=Map.of("helmet",2,"chestplate",6,"leggings",5,"boots",2);
        var mining=Map.of("axe",Blocks.OAK_LOG,"pickaxe",Blocks.DIAMOND_ORE,"shovel",Blocks.DIRT);
        for (String name:List.of("helmet","chestplate","leggings","boots","sword","pickaxe","axe","hoe","shovel")) {
            var item=game.take("ic2:bronze_"+name);
            check(item.getMaxDamage()==durability.getOrDefault(name,350) && !item.isDamaged(),"Durability "+name);
            check(item.isValidRepairItem(repair) && !item.isValidRepairItem(copper),"Repair material "+name);
            if (armor.containsKey(name)) {
                var slot=armor.get(name);
                check(item.get(DataComponents.EQUIPPABLE).slot()==slot,"Wrong slot "+name);
                double[] points={0};
                item.forEachModifier(slot,(attribute,bonus)-> {
                    if (attribute.equals(Attributes.ARMOR)) points[0]+=bonus.amount();
                });
                check(points[0]==protection.get(name),"Armor rating "+name);
            }
            if (mining.containsKey(name)) {
                var state=mining.get(name).defaultBlockState();
                check(item.getDestroySpeed(state)==5 && item.isCorrectToolForDrops(state),"Harvest "+name);
            }
            if (name.equals("pickaxe"))
                check(!item.isCorrectToolForDrops(Blocks.OBSIDIAN.defaultBlockState()),"Bronze mined obsidian");
            game.note("workshop",id(item),1);
            game.save(item);
        }
        check(game.issued("ic2:bronze_ingot")-cost==35,"Expected 24 armor + 11 tool ingots");
        game.note("bronze","ingots",35);
        game.save(repair);
        game.save(copper);
        var pos=new BlockPos(9,201,10);
        for (var name:List.of("hoe","shovel")) {
            site.place(pos,"dirt");
            var tool=game.use(game.take("ic2:bronze_"+name),pos,Direction.UP);
            check(tool.getDamageValue()==1 && level.getBlockState(pos).is(name.equals("hoe") ? Blocks.FARMLAND : Blocks.DIRT_PATH),
                    "Transform dirt with "+name);
            game.note("wear",id(tool),1);
            game.save(tool);
            level.removeBlock(pos,false);
        }
    }

    private int eu(BlockPos pos) {
        return level.getBlockEntity(pos).saveCustomOnly(level.registryAccess()).getIntOr("ic2Energy",-1);
    }

    private void wires() {
        var start=new BlockPos(11,200,12);
        var generator=(Container)site.place(start,"ic2:generator");
        site.place(start.north(),"ic2:insulated_copper_cable");
        var storage=(Container)site.place(start.north(2),"ic2:batbox");
        var state=level.getBlockState(start.north(2));
        level.setBlockAndUpdate(start.north(2),state.setValue(BlockStateProperties.FACING,Direction.NORTH));
        site.place(start.north(3),"ic2:insulated_copper_cable");
        var mill=(Container)site.place(start.north(4),"ic2:macerator");
        site.insert(generator,0,game.take("coal"));
        site.insert(mill,0,game.take("raw_copper"));
        for (int time=0;time<600;time++) {
            if (time==550) site.insert(storage,0,game.take("ic2:drill"));
            for (int i=0;i<5;i++) site.tick(start.north(i));
            EnergyNetwork.finishTick(level.getServer());
        }
        var output=mill.removeItemNoUpdate(1);
        var drill=storage.removeItemNoUpdate(0);
        int charge=EnergizedItem.charge(drill);
        int balance=eu(start)+eu(start.north(2))+eu(start.north(4))+charge+600;
        check(generator.getItem(0).isEmpty() && mill.getItem(0).isEmpty()
                && id(output).equals("ic2:crushed_copper") && output.getCount()==2,"Cable output "+output);
        check(charge>0 && balance==4000,"Physical network EU "+balance+" drill "+charge);
        game.note("wire_EU","raw_copper",600);
        game.note("wire_EU","drill",charge);
        game.note("wire_EU","storage",balance-charge-600);
        game.note("wire_fuel","coal",1);
        game.save(output);
        game.save(drill);
    }
}
