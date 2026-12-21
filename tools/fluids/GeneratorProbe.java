package ic2test.cells;

import com.mojang.authlib.GameProfile;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;

/** Black-box server tests. No IC2 implementation is loaded on the test mod's compile classpath. */
final class GeneratorProbe {
    private static final Set<String> GENERATORS=Set.of("wind_generator","solar_generator","geo_generator",
            "water_generator","kinetic_generator","stirling_generator","rt_generator","semifluid_generator",
            "solid_heat_generator","steam_repressurizer","rt_heat_generator","electric_kinetic_generator",
            "stirling_kinetic_generator","fluid_heat_generator","solar_distiller","fermenter","condenser",
            "steam_kinetic_generator","steam_generator","wind_kinetic_generator","water_kinetic_generator");

    private static Item item(String path) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("ic2",path)).orElseThrow();
    }
    private static void require(boolean success, String message) {
        if (!success) throw new AssertionError("Generator: "+message);
    }
    static void verify(ServerLevel level) {
        var target=new BlockPos(12,215,11);
        var missing=new HashSet<>(GENERATORS);
        require(level.isEmptyBlock(target),"test position occupied");
        try (var reader=new BufferedReader(new InputStreamReader(
                GeneratorProbe.class.getResourceAsStream("screens.tsv"), StandardCharsets.UTF_8))) {
            for (String line;(line=reader.readLine())!=null;) {
                var fields=line.split("\t",-1);
                String id=fields[0];
                if (!missing.remove(id)) continue;
                var player=new Player(level,new GameProfile(UUID.randomUUID(),"EnergyTester")) {
                    @Override public GameType gameMode() { return GameType.SURVIVAL; }
                };
                player.setPos(12.5,214,9.5);
                var block=BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("ic2",id)).orElseThrow();
                level.setBlockAndUpdate(target,block.defaultBlockState());
                var tile=(BaseContainerBlockEntity)level.getBlockEntity(target);
                var menu=tile.createMenu(1,player.getInventory(),player);
                require(menu!=null && menu.slots.size()==Integer.parseInt(fields[4]),id+" slot count");
                var slots=fields[5].split(";");
                int first=-1;
                for (int i=0;i<menu.slots.size();i++) {
                    var slot=menu.getSlot(i);
                    require(slots[i].startsWith(slot.x+","+slot.y+","),id+" coordinate "+i);
                    boolean playerSlot=slot.container==player.getInventory();
                    require(playerSlot==slots[i].endsWith(",Slot"),id+" slot owner "+i);
                    if (playerSlot && first<0) first=i;
                    if (!playerSlot) {
                        int expected=switch (id) {
                            case "rt_generator","rt_heat_generator" -> 1;
                            case "electric_kinetic_generator" -> i<46?1:64;
                            case "steam_kinetic_generator" -> i==37?1:64;
                            case "condenser" -> i>=40?1:64;
                            default -> 64;
                        };
                        require(slot.getMaxStackSize()==expected,id+" stack limit "+i);
                    }
                }
                require(!menu.clickMenuButton(player,1),id+" inactive menu");
                player.containerMenu=menu;
                require(menu.stillValid(player) && !menu.clickMenuButton(player,14)
                        && !menu.clickMenuButton(player,-1),id+" invalid event");
                if (!id.equals("steam_generator")) require(!menu.clickMenuButton(player,1),id+" boiler controls");
                if (first>=0) {
                    menu.getSlot(first).set(new ItemStack(Items.DIAMOND,5));
                    require(menu.quickMoveStack(player,first).isEmpty() && menu.getSlot(first).getItem().getCount()==5,
                            id+" rejected stack moved between player slots");
                    player.getInventory().clearContent();
                }
                var pack=new ItemStack(item("jetpack"));
                CustomData.update(DataComponents.CUSTOM_DATA,pack,tag->tag.putInt("ic2Tank",30000));
                int empty=switch (id) {
                    case "stirling_kinetic_generator","fermenter" -> 38;
                    case "solar_distiller","condenser" -> 37;
                    default -> -1;
                };
                if (empty>=0) {
                    for (String portable:new String[]{"jetpack","cf_pack","foam_sprayer"})
                        require(menu.getSlot(empty).mayPlace(new ItemStack(item(portable))),id+" "+portable);
                    require(!menu.getSlot(empty).mayPlace(pack),id+" already full pack");
                }
                var sided=(WorldlyContainer)tile;
                if (id.equals("condenser") || id.equals("electric_kinetic_generator")) {
                    int discharge=id.equals("condenser")?36:46;
                    var powder=new ItemStack(item("energium_dust"),3);
                    var slot=menu.getSlot(discharge);
                    require(slot.mayPlace(powder) && !slot.mayPlace(new ItemStack(item("re_battery"))),id+" discharge");
                    for (Direction face:Direction.values())
                        require(!sided.canPlaceItemThroughFace(slot.getContainerSlot(),powder,face),id+" protected discharge");
                    shift(player,menu,first,item("energium_dust"),3);
                }
                switch (id) {
                    case "steam_generator" -> {
                        int flow=0,pressure=0,button=0;
                        for (int step=1000;step>0;step/=10) {
                            for (int i=0;i<(step==1?2:4);i++) {
                                int sign=(i%2)*2-1;
                                if (i<2) flow=Math.clamp(flow+sign*step,0,1000);
                                else pressure=Math.clamp(pressure+sign*step/10,0,300);
                                require(menu.clickMenuButton(player,button),"boiler action "+button);
                                var data=tile.saveCustomOnly(level.registryAccess());
                                require(data.getIntOr("flow",-1)==flow && data.getIntOr("pressure",-1)==pressure,
                                        "boiler values after button "+button);
                                button++;
                            }
                        }
                        require(!menu.clickMenuButton(player,Integer.MAX_VALUE),"overflow");
                    }
                    case "geo_generator" -> {
                        require(menu.getSlot(0).mayPlace(pack) && menu.getSlot(0).mayPlace(new ItemStack(Items.WATER_BUCKET)),
                                id+" empty tank accepts filled containers");
                        shift(player,menu,first,item("lava_cell"),5);
                        var battery=new ItemStack(item("re_battery"));
                        var returned=new ItemStack(item("fluid_cell"));
                        tile.setItem(8,battery);
                        tile.setItem(1,returned);
                        require(sided.canTakeItemThroughFace(8,battery,Direction.UP)
                                && !sided.canTakeItemThroughFace(1,returned,Direction.UP)
                                && sided.canTakeItemThroughFace(1,returned,Direction.DOWN)
                                && !sided.canTakeItemThroughFace(8,battery,Direction.DOWN)
                                && sided.canTakeItemThroughFace(1,returned,Direction.EAST),id+" preferred output face");
                        tile.clearContent();
                        require(!menu.getSlot(1).mayPlace(new ItemStack(Items.LAVA_BUCKET)),id+" output");
                    }
                    case "water_generator" -> shift(player,menu,first,item("water_cell"),7);
                    case "rt_heat_generator","rt_generator" -> shift(player,menu,first,item("rtg_pellet"),10);
                    case "electric_kinetic_generator" -> shift(player,menu,first,item("electric_motor"),13);
                    case "stirling_kinetic_generator" -> {
                        shift(player,menu,first,item("water_cell"),9);
                        require(!menu.getSlot(36).mayPlace(new ItemStack(item("coolant_cell"))),"one-way heat conversion only");
                    }
                    case "semifluid_generator","fluid_heat_generator" -> {
                        var input=menu.getSlot(id.equals("semifluid_generator")?0:36);
                        require(input.mayPlace(pack) && !input.mayPlace(new ItemStack(item("jetpack")))
                                && !input.mayPlace(new ItemStack(item("biomass_cell"))),id+" gas and biomass");
                        shift(player,menu,first,item("biogas_cell"),5);
                    }
                    case "water_kinetic_generator","wind_kinetic_generator" -> {
                        require(menu.getSlot(36).mayPlace(new ItemStack(item("rotor_wood")))==id.startsWith("wind_"),
                                id+" rotor type");
                        for (String material:new String[]{"bronze","iron","steel","carbon"})
                            shift(player,menu,first,item("rotor_"+material),1);
                    }
                    case "solid_heat_generator" -> {
                        shift(player,menu,first,Items.COAL,32);
                        var can=new ItemStack(item("filled_fuel_can"));
                        CustomData.update(DataComponents.CUSTOM_DATA,can,t->t.putInt("value",40));
                        require(menu.getSlot(0).mayPlace(can),id+" filled fuel can");
                        CustomData.update(DataComponents.CUSTOM_DATA,can,t->t.putInt("value",8001));
                        require(!menu.getSlot(0).mayPlace(can) && !menu.getSlot(0).mayPlace(new ItemStack(Items.LAVA_BUCKET)),
                                id+" unsafe fuels");
                        var emptyCan=new ItemStack(item("empty_fuel_can"));
                        var ashes=new ItemStack(item("ashes"));
                        tile.setItem(0,emptyCan);
                        tile.setItem(1,ashes);
                        require(sided.canTakeItemThroughFace(0,emptyCan,Direction.NORTH)
                                && !sided.canTakeItemThroughFace(1,ashes,Direction.NORTH)
                                && !sided.canTakeItemThroughFace(0,emptyCan,Direction.DOWN)
                                && sided.canTakeItemThroughFace(1,ashes,Direction.DOWN),id+" fuel side priority");
                        tile.clearContent();
                    }
                    case "solar_distiller" -> shift(player,menu,first,Items.WATER_BUCKET,1);
                    case "fermenter" -> {
                        shift(player,menu,first,item("biomass_cell"),12);
                        var upgrade=item("advanced_pulling_upgrade");
                        menu.getSlot(42).set(new ItemStack(upgrade,2));
                        menu.getSlot(first).set(new ItemStack(upgrade,3));
                        require(!menu.quickMoveStack(player,first).isEmpty() && !menu.getSlot(41).hasItem()
                                && menu.getSlot(42).getItem().getCount()==5,id+" merge before empty");
                        require(!menu.quickMoveStack(player,42).isEmpty() && player.getInventory().countItem(upgrade)==5,
                                id+" module conservation");
                    }
                    case "condenser" -> shift(player,menu,first,item("heat_vent"),6);
                    case "steam_kinetic_generator" -> shift(player,menu,first,item("steam_turbine"),1);
                }
                if (id.equals("water_generator") || id.equals("wind_generator")) {
                    tile.setItem(8,new ItemStack(item("re_battery")));
                    var view=tile.getUpdateTag(level.registryAccess());
                    require(view.contains("ic2RotorEpoch") && view.contains("ic2RotorSpeed")
                            && !view.contains("Items") && !view.contains("ic2Energy"),id+" rotor snapshot");
                    tile.clearContent();
                }
                player.setPos(78,213,77);
                require(!menu.stillValid(player) && !menu.clickMenuButton(player,1)
                        && menu.quickMoveStack(player,0).isEmpty(),id+" out of range");
                player.containerMenu=player.inventoryMenu;
                player.setPos(12.5,214,9.5);
                menu.removed(player);
                if (id.equals("solar_generator")) {
                    tile.setItem(1,new ItemStack(Items.DIAMOND,13));
                    var recovered=tile.createMenu(2,player.getInventory(),player);
                    player.containerMenu=recovered;
                    require(recovered.slots.size()==38 && !recovered.getSlot(37).mayPlace(new ItemStack(Items.DIAMOND)),
                            "legacy recovery is output-only");
                    require(!recovered.quickMoveStack(player,37).isEmpty() && recovered.quickMoveStack(player,37).isEmpty()
                            && player.getInventory().countItem(Items.DIAMOND)==13,"legacy recovery exactly once");
                    player.containerMenu=player.inventoryMenu;
                    recovered.removed(player);
                }
                level.setBlockAndUpdate(target,Blocks.AIR.defaultBlockState());
                require(!menu.stillValid(player) && !menu.clickMenuButton(player,1),id+" stale menu");
            }
            require(missing.isEmpty(),"missing "+missing);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            level.setBlockAndUpdate(target,Blocks.AIR.defaultBlockState());
        }
    }

    private static void shift(Player player,AbstractContainerMenu menu,int first,Item item,int count) {
        player.getInventory().clearContent();
        menu.getSlot(first).set(new ItemStack(item,count));
        require(!menu.quickMoveStack(player,first).isEmpty(),"could not shift "+item);
        int moved=0;
        for (int n=0;n<menu.slots.size();n++) {
            var slot=menu.getSlot(n);
            if (slot.container==player.getInventory() || !slot.hasItem()) continue;
            int amount=slot.getItem().getCount();
            require(slot.getItem().is(item) && amount<=slot.getMaxStackSize(),"slot cap "+item);
            moved+=amount;
            require(!menu.quickMoveStack(player,n).isEmpty() && !slot.hasItem(),"return "+item);
        }
        require(moved>0 && player.getInventory().countItem(item)==count,"conservation "+item);
    }
}
