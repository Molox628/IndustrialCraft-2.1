package ic2test.cells;

import com.mojang.authlib.GameProfile;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Exercise production menu clicks through vanilla interfaces. No production IC2 class or packet is imported. */
final class AutomationProbe {
    private static final Set<String> IDS = Set.of("tank","iron_tank","bronze_tank","steel_tank","iridium_tank",
            "wooden_storage_box","bronze_storage_box","iron_storage_box","steel_storage_box","iridium_storage_box",
            "item_buffer","item_buffer_2","batch_crafter","sorting_machine","fluid_regulator","fluid_distributor",
            "weighted_fluid_distributor","weighted_item_distributor","rci_lzh","rci_rsh",
            "chargepad_batbox","chargepad_cesu","chargepad_mfe","chargepad_mfsu",
            "cesu","mfe","mfsu","lv_transformer","mv_transformer","hv_transformer","ev_transformer");
    private static final BlockPos TARGET = new BlockPos(13,211,11);
    private final ServerLevel level;
    private final Player player;
    private final BaseContainerBlockEntity tile;
    private final AbstractContainerMenu menu;
    private final String id;

    private AutomationProbe(ServerLevel level,String[] row) {
        this.level = level;
        this.id = row[0];
        this.player = new Player(level,new GameProfile(UUID.randomUUID(),"AutomationTest")) {
            @Override public GameType gameMode() { return GameType.SURVIVAL; }
        };
        player.setPos(13.5,210,8.5);
        var block = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("ic2",id)).orElseThrow();
        level.setBlockAndUpdate(TARGET,block.defaultBlockState());
        tile = (BaseContainerBlockEntity)level.getBlockEntity(TARGET);
        menu = tile.createMenu(1,player.getInventory(),player);
        check(menu != null && menu.slots.size() == Integer.parseInt(row[4]),"size");
        check(!menu.clickMenuButton(player,0),"unbound action");
        player.containerMenu = menu;
        check(menu.stillValid(player) && !menu.clickMenuButton(player,999) && !menu.clickMenuButton(player,-1),
                "unexpected event");
        var points = row[5].split(";");
        var physical = new HashSet<Integer>();
        var samples = new HashSet<Integer>();
        var inventory = new HashSet<Integer>();
        for (int i = 0; i < points.length; i++) {
            var slot = menu.getSlot(i);
            var expected = points[i].split(",");
            check(slot.x == Integer.parseInt(expected[0]) && slot.y == Integer.parseInt(expected[1]),"geometry "+i);
            int index = slot.getContainerSlot();
            switch (expected[2]) {
                case "Slot" -> check(slot.container == player.getInventory() && inventory.add(index),"player "+i);
                case "SlotArmor" -> check(slot.container == player.getInventory() && index == i
                        && index >= 36 && index <= 39,"equipment "+i);
                case "SlotInvSlot" -> check(slot.container == tile && physical.add(index),"physical "+i);
                case "SlotHologramSlot" -> check(slot.container != tile && slot.container != player.getInventory()
                        && samples.add(index) && !slot.mayPickup(player) && !slot.mayPlace(new ItemStack(Items.DIAMOND))
                        && !menu.canDragTo(slot) && !menu.canTakeItemForPickAll(new ItemStack(Items.DIAMOND),slot),
                        "ghost "+i);
                default -> throw new AssertionError("Unknown slot type "+points[i]);
            }
        }
        check(inventory.size() == 36,"player inventory");
    }

    static void verify(ServerLevel level) {
        if (!level.isEmptyBlock(TARGET)) throw new AssertionError("Automation menu test area is occupied");
        var remaining = new HashSet<>(IDS);
        try (var reader = new BufferedReader(new InputStreamReader(
                AutomationProbe.class.getResourceAsStream("screens.tsv"),StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null;) {
                var fields = line.split("\t");
                if (!remaining.remove(fields[0])) continue;
                try {
                    new AutomationProbe(level,fields).exercise();
                } finally {
                    if (level.getBlockEntity(TARGET) instanceof BaseContainerBlockEntity tile) tile.clearContent();
                    level.setBlockAndUpdate(TARGET,Blocks.AIR.defaultBlockState());
                }
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        if (!remaining.isEmpty()) throw new AssertionError("Missing automation or transport menus "+remaining);
    }

    private void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(id+" "+message);
    }
    private static Item item(String name) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("ic2",name)).orElseThrow();
    }
    private CompoundTag saved() { return tile.saveCustomOnly(level.registryAccess()); }
    private void shift(int from,int to, Item item,int amount) {
        player.getInventory().clearContent();
        menu.getSlot(from).set(new ItemStack(item,amount));
        check(!menu.quickMoveStack(player,from).isEmpty() && !menu.getSlot(from).hasItem()
                && menu.getSlot(to).getItem().is(item) && menu.getSlot(to).getItem().getCount() == amount,
                "shift insert "+from+" -> "+to+" "+item);
        check(!menu.quickMoveStack(player,to).isEmpty() && !menu.getSlot(to).hasItem()
                && player.getInventory().countItem(item) == amount,"shift return "+item);
        player.getInventory().clearContent();
    }

    private void ghost(int index,int button,int expected) {
        var before = menu.getCarried().copy();
        menu.clicked(index,button,ContainerInput.PICKUP,player);
        check(ItemStack.matches(before,menu.getCarried()) && menu.getSlot(index).getItem().getCount() == expected,
                "cursor changed or wrong sample "+index+" expected "+expected+" got "+menu.getSlot(index).getItem());
        check(tile.isEmpty() && player.getInventory().isEmpty(),"sample became stock");
    }
    private void attemptExtraction(int index) {
        var sample = menu.getSlot(index).getItem().copy();
        check(!sample.isEmpty(),"no sample to test");
        menu.setCarried(ItemStack.EMPTY);
        for (var click : ContainerInput.values()) {
            if (click == ContainerInput.PICKUP) continue;
            menu.clicked(index,0,click,player);
        }
        menu.clicked(index,40,ContainerInput.SWAP,player);
        check(menu.quickMoveStack(player,index).isEmpty() && menu.getSlot(index).remove(1).isEmpty()
                && ItemStack.matches(menu.getSlot(index).getItem(),sample) && menu.getCarried().isEmpty()
                && tile.isEmpty() && player.getInventory().isEmpty(),"extracted sample");
    }

    private void batch() {
        check(menu.quickMoveStack(player,37).isEmpty(),"transferred absent sample");
        menu.setCarried(new ItemStack(Items.OAK_PLANKS,9));
        ghost(37,0,1);
        ghost(40,1,1);
        attemptExtraction(37);
        check(saved().getCompoundOrEmpty("ic2Ghosts").getListOrEmpty("Items").size()==2,"grid persistence");
        menu.getSlot(0).set(new ItemStack(Items.BIRCH_PLANKS,9));
        check(!menu.quickMoveStack(player,0).isEmpty() && !menu.getSlot(0).hasItem()
                && tile.getItem(0).getCount()==5 && tile.getItem(3).getCount()==4,"ingredient balancing");
        check(!menu.quickMoveStack(player,47).isEmpty(),"shift output");
        // Remaining ingredients are redistributed after a shift. All nine must still belong to the player or machine.
        check(player.getInventory().countItem(Items.BIRCH_PLANKS) + tile.countItem(Items.BIRCH_PLANKS)==9,
                "balance changed total");
        check(!menu.getSlot(46).mayPlace(new ItemStack(Items.STICK))
                && menu.getSlot(65).mayPlace(new ItemStack(item("advanced_ejector_upgrade")))
                && !menu.getSlot(65).mayPlace(new ItemStack(item("fluid_ejector_upgrade")))
                && !menu.getSlot(47).mayPlace(new ItemStack(Items.DIAMOND)),"column validation");
        tile.clearContent();
        player.getInventory().clearContent();
        ghost(37,1,0);
        ghost(40,0,0);
        check(saved().getCompoundOrEmpty("ic2Ghosts").getListOrEmpty("Items").isEmpty(),"stale recipe");
    }

    private void sorting() {
        int east = 51 + 35;
        menu.setCarried(new ItemStack(Items.GOLD_INGOT,7));
        ghost(east,0,7);
        ghost(east,1,8);
        ghost(east,0,15);
        attemptExtraction(east);
        ghost(east,1,7);
        menu.setCarried(new ItemStack(Items.IRON_INGOT,11));
        ghost(east,1,11);
        check(menu.getSlot(east).getItem().is(Items.IRON_INGOT),"right-click replacement");
        menu.setCarried(ItemStack.EMPTY);
        check(menu.clickMenuButton(player,5) && saved().getIntOr("ic2Default",-1)==5
                && !menu.clickMenuButton(player,6),"default direction");
        ghost(east,0,0);
        var controls = (WorldlyContainer)tile;
        for (var face : Direction.values()) for (int slot : controls.getSlotsForFace(face))
            check(slot >= 0 && slot < 11,"automation reached a filter or transformer");
        check(!menu.getSlot(36).mayPlace(new ItemStack(Items.REDSTONE))
                && menu.getSlot(37).mayPlace(new ItemStack(item("transformer_upgrade")))
                && !menu.getSlot(37).mayPlace(new ItemStack(item("overclocker_upgrade"))),"upgrade policy");
        shift(0,40,Items.DIAMOND,11);
    }

    private void weighted() {
        check(tile.getBlockState().getValue(BlockStateProperties.FACING) == Direction.NORTH,"default facing");
        check(!menu.clickMenuButton(player,1) && !menu.clickMenuButton(player,30),"intake was selectable");
        check(menu.clickMenuButton(player,4) && menu.clickMenuButton(player,27)
                && Arrays.equals(saved().getIntArray("ic2Priority").orElseThrow(),new int[]{5,4}),"compact priorities");
        check(menu.clickMenuButton(player,0)
                && Arrays.equals(saved().getIntArray("ic2Priority").orElseThrow(),new int[]{1,4}),"replace priority");
        check(menu.clickMenuButton(player,0)
                && Arrays.equals(saved().getIntArray("ic2Priority").orElseThrow(),new int[]{4}),"remove priority");
    }

    private void buffer(int first, int module, int count, Item upgrade) {
        int from = first == 36 ? 0 : 13;
        shift(from,first,upgrade,2); // Ordinary stock takes precedence over internal modules in ContainerBase.
        for (int i = 0; i < count; i++) menu.getSlot(first+i).set(new ItemStack(Items.DIRT,64));
        shift(from,module,upgrade,2);
        tile.clearContent();
    }

    private void power() {
        boolean transformer = id.endsWith("_transformer"), pad = id.startsWith("chargepad_");
        int cycles = transformer ? 3 : pad ? 2 : 7;
        for (int i = 1; i <= cycles; i++) {
            int expected = i % cycles;
            check(menu.clickMenuButton(player,transformer ? expected : 0)
                    && saved().getIntOr("ic2Mode",-1)==expected,"saved mode "+expected);
        }
        check(!menu.clickMenuButton(player,transformer ? 3 : 1),"unknown mode");
        menu.getSlot(0).set(new ItemStack(Items.DIAMOND,3));
        check(menu.quickMoveStack(player,0).isEmpty() && menu.getSlot(0).getItem().getCount()==3,
                "unexpected inventory shuffle");
        player.getInventory().clearContent();
        if (transformer) return;
        int charge = pad ? 36 : 40;
        check(!menu.getSlot(charge).mayPlace(new ItemStack(Items.REDSTONE))
                && !menu.getSlot(charge+1).mayPlace(new ItemStack(item("re_battery"))),"wrong electrical direction");
        shift(0,charge,item("re_battery"),1);
        shift(0,charge+1,Items.REDSTONE,3);
        if (!pad) {
            check(menu.getSlot(36).mayPlace(new ItemStack(Items.DIAMOND_BOOTS))
                    && !menu.getSlot(39).mayPlace(new ItemStack(Items.DIAMOND_BOOTS)),"inverted armor");
            menu.getSlot(0).set(new ItemStack(Items.DIAMOND_BOOTS));
            menu.clicked(0,0,ContainerInput.PICKUP,player);
            menu.clicked(36,0,ContainerInput.PICKUP,player);
            check(menu.getCarried().isEmpty() && player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.FEET)
                    .is(Items.DIAMOND_BOOTS),"armor not equipped");
            menu.clicked(36,0,ContainerInput.PICKUP,player);
            menu.clicked(0,0,ContainerInput.PICKUP,player);
            check(menu.getCarried().isEmpty() && menu.getSlot(0).hasItem()
                    && !menu.getSlot(36).hasItem(),"armor did not return");
            player.getInventory().clearContent();
        }
    }

    private void exercise() {
        switch (id) {
            case "chargepad_batbox","chargepad_cesu","chargepad_mfe","chargepad_mfsu",
                    "cesu","mfe","mfsu","lv_transformer","mv_transformer","hv_transformer","ev_transformer" -> power();
            case "batch_crafter" -> batch();
            case "sorting_machine" -> sorting();
            case "weighted_item_distributor" -> { weighted(); shift(0,36,Items.APPLE,9); }
            case "weighted_fluid_distributor" -> { weighted(); shift(0,36,item("fluid_cell"),7); }
            case "fluid_distributor" -> {
                shift(0,36,Items.BUCKET,2);
                check(menu.clickMenuButton(player,0) && saved().getBooleanOr("ic2Mode",false)
                        && !menu.clickMenuButton(player,1),"concentration mode");
            }
            case "fluid_regulator" -> {
                shift(0,37,item("water_cell"),3);
                shift(0,36,Items.REDSTONE,6);
                for (int button : new int[]{0,0,4,4,1,2,3,8}) check(menu.clickMenuButton(player,button),"rate button");
                check(saved().getIntOr("ic2Rate",-1)==111 && saved().getBooleanOr("ic2Mode",false)
                        && menu.clickMenuButton(player,9) && !saved().getBooleanOr("ic2Mode",true)
                        && !menu.clickMenuButton(player,10),"regulator boundaries");
            }
            case "item_buffer" -> {
                shift(0,36,Items.CARROT,11);
                buffer(36,84,48,item("advanced_ejector_upgrade"));
                check(!menu.getSlot(84).mayPlace(new ItemStack(item("pulling_upgrade"))),"large buffer pull");
            }
            case "item_buffer_2" -> {
                shift(13,4,Items.DIAMOND,9);
                buffer(4,0,9,item("advanced_pulling_upgrade"));
            }
            case "rci_lzh", "rci_rsh" -> {
                boolean rsh = id.equals("rci_rsh");
                var coolant = rsh ? Items.REDSTONE_BLOCK : Items.LAPIS_BLOCK;
                var wrong = rsh ? Items.LAPIS_BLOCK : Items.REDSTONE_BLOCK;
                shift(13,4,coolant,3);
                shift(13,0,item("advanced_pulling_upgrade"),2);
                shift(13,0,item("pulling_upgrade"),1);
                check(!menu.getSlot(0).mayPlace(new ItemStack(item("ejector_upgrade")))
                        && !menu.getSlot(1).mayPlace(new ItemStack(item("fluid_pulling_upgrade")))
                        && !menu.getSlot(4).mayPlace(new ItemStack(wrong)),"injector role");
                var transport = (WorldlyContainer)tile;
                for (var face : Direction.values()) {
                    int[] inputs = transport.getSlotsForFace(face);
                    check(inputs.length == 9 && Arrays.stream(inputs).distinct().count() == 9,"input count");
                    for (int index : inputs) {
                        var stack = new ItemStack(coolant);
                        check(index >= 0 && index < 9 && transport.canPlaceItemThroughFace(index,stack,face)
                                && !transport.canTakeItemThroughFace(index,stack,face),"sided coolant");
                    }
                    check(!transport.canPlaceItemThroughFace(9,new ItemStack(item("pulling_upgrade")),face)
                            && !transport.canPlaceItemThroughFace(13,new ItemStack(Items.REDSTONE),face),
                            "automated upgrade or internal discharge");
                }
                menu.getSlot(13).set(new ItemStack(Items.REDSTONE,9));
                check(menu.quickMoveStack(player,13).isEmpty() && tile.isEmpty()
                        && player.getInventory().countItem(Items.REDSTONE)==9,"hidden discharge reached by shift");
                player.getInventory().clearContent();
            }
            case "tank" -> {
                shift(4,0,item("fluid_pulling_upgrade"),2);
                check(!menu.getSlot(0).mayPlace(new ItemStack(item("pulling_upgrade"))),"item module in tank");
            }
            default -> {
                int stock = menu.slots.size()-36;
                if (stock == 0) {
                    menu.getSlot(0).set(new ItemStack(Items.DIAMOND,3));
                    check(menu.quickMoveStack(player,0).isEmpty() && player.getInventory().countItem(Items.DIAMOND)==3,
                            "item lost in portable tank");
                } else shift(stock,0,Items.DIAMOND,16);
            }
        }
        menu.getSlot(0).set(new ItemStack(Items.DIAMOND,3));
        player.setPos(90,210,90);
        menu.clicked(0,0,ContainerInput.PICKUP,player);
        check(menu.getCarried().isEmpty() && menu.getSlot(0).getItem().getCount()==3,"remote inventory click");
        check(!menu.stillValid(player) && !menu.clickMenuButton(player,0) && menu.quickMoveStack(player,0).isEmpty(),
                "remote operation");
        player.containerMenu = player.inventoryMenu;
        menu.removed(player);
    }
}
