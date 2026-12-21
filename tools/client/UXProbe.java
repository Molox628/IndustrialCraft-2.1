package ic2probe;

import dev.architectury.event.events.client.ClientTickEvent;
import ic2.port.MachineMenu;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Separate test mod. Only test worlds with an explicit marker in disposable profiles may run this. */
final class UXProbe {
    private static int ticks, step, sleep, initialMode;
    private static GuiSurvey survey;
    private static IconSurvey icons;
    private static VehiclesProbe vehicles;
    private static MiningSurvey mining;
    private static ChargeSurvey charges;
    private static AdvancedSurvey advanced;
    private static CellSurvey cells;
    private static HandsProbe hands;
    private static EquipmentProbe equipment;
    private static CropSurvey crops;
    private static TerrainSurvey terrain;
    private static EffectsSurvey effects;
    private static ConstructionSurvey construction;
    private static SurvivalSurvey survival;
    private static InteractionProbe interactions;
    static void init() {
        if (Files.isRegularFile(Path.of("ic2-local-probe")) && Boolean.getBoolean("ic2.runProbe"))
            if (Boolean.getBoolean("ic2.assetSetup")) AssetSetupProbe.init();
            else if (System.getProperty("ic2.peers")!=null) Multiplayer.init(System.getProperty("ic2.peers"));
            else ClientTickEvent.CLIENT_POST.register(UXProbe::run);
    }
    static void commands(Minecraft mc, String... commands) {
        var server = mc.getSingleplayerServer();
        server.execute(() -> {
            var source = server.createCommandSourceStack().withSuppressedOutput();
            for (String c : commands) server.getCommands().performPrefixedCommand(source, c);
        });
    }
    static void screenshot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name+".png", mc.gameRenderer.mainRenderTarget(), 1,
                message -> System.out.println("IC2_CAPTURE " + name + " " + message.getString()));
    }
    static void open(Minecraft mc, int x) {
        var pos = new BlockPos(x, 78, 8);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0, .5), Direction.SOUTH, pos, false);
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
    }
    private static MachineMenu menu(Minecraft mc, String name) {
        if (!(mc.player.containerMenu instanceof MachineMenu m) || !m.name.equals(name) || mc.gui.screen() == null)
            throw new IllegalStateException("Expected "+name+", received "+mc.player.containerMenu+" "+mc.gui.screen());
        return m;
    }
    private static int playerCount(Minecraft mc, String id) {
        int count=0;
        for (var s:mc.player.getInventory().getNonEquipmentItems())
            if (BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(id)) count+=s.getCount();
        return count;
    }
    private static void run(Minecraft mc) {
        if (step<0 || mc.player==null || mc.gameMode==null || mc.level==null || mc.getSingleplayerServer()==null) return;
        if (mc.getSingleplayerServer().getPlayerCount()!=1 || !mc.getSingleplayerServer().getWorldPath(
                net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize().equals(
                mc.gameDirectory.toPath().resolve("saves/IC2Review").toAbsolutePath().normalize())) return;
        if (icons==null && survey==null && vehicles==null && mining==null && charges==null && advanced==null && cells==null && equipment==null && hands==null && crops==null && terrain==null && effects==null && construction==null && survival==null && step==0 && (mc.gui.screen()!=null || mc.gui.overlay()!=null || ++ticks<25)) return;
        if (Boolean.getBoolean("ic2.vehicles")) {
            try {
                if (vehicles==null) vehicles=new VehiclesProbe();
                if (vehicles.tick(mc)) {
                    step=-1;
                    System.out.println("IC2_CLIENT_PASS vehicles");
                }
            } catch (Throwable error) {
                step=-1;
                System.out.println("IC2_CLIENT_FAIL vehicles "+error);
                error.printStackTrace();
            }
            return;
        }
        if (Boolean.getBoolean("ic2.mining")) {
            try {
                if (mining==null) mining=new MiningSurvey();
                if (mining.tick(mc)) {
                    step=-1;
                    System.out.println("IC2_CLIENT_PASS mining");
                }
            } catch (Throwable error) {
                step=-1;
                System.out.println("IC2_CLIENT_FAIL mining "+error);
                error.printStackTrace();
            }
            return;
        }
        if (Boolean.getBoolean("ic2.charges")) {
            try {
                if (charges==null) charges=new ChargeSurvey();
                if (charges.tick(mc)) {
                    step=-1;
                    System.out.println("IC2_CLIENT_PASS charges");
                }
            } catch (Throwable error) {
                step=-1;
                System.out.println("IC2_CLIENT_FAIL charges "+error);
                error.printStackTrace();
            }
            return;
        }
        if (Boolean.getBoolean("ic2.advanced")) {
            try {
                if (advanced==null) advanced=new AdvancedSurvey();
                if (advanced.tick(mc)) {
                    step=-1;
                    System.out.println("IC2_CLIENT_PASS advanced");
                }
            } catch (Throwable error) {
                step=-1;
                System.out.println("IC2_CLIENT_FAIL advanced "+error);
                error.printStackTrace();
            }
            return;
        }
        if (Boolean.getBoolean("ic2.cells")) {
            try {
                if (cells==null) cells=new CellSurvey();
                if (cells.tick(mc)) {
                    step=-1;
                    System.out.println("IC2_CLIENT_PASS cells");
                }
            } catch (Throwable error) {
                step=-1;
                System.out.println("IC2_CLIENT_FAIL cells "+error);
                error.printStackTrace();
            }
            return;
        }
        if (Boolean.getBoolean("ic2.hands")) {
            try {
                if (hands==null) hands=new HandsProbe();
                if (hands.tick(mc)) {
                    step=-1;
                    System.out.println("IC2_CLIENT_PASS hands");
                }
            } catch (Throwable error) {
                step=-1;
                System.out.println("IC2_CLIENT_FAIL hands "+error);
                error.printStackTrace();
            }
            return;
        }
        if (Boolean.getBoolean("ic2.equipment")) {
            try {
                if (equipment==null) equipment=new EquipmentProbe();
                if (equipment.tick(mc)) {
                    RecipeViewerProbe.verify();
                    step=-1;
                    System.out.println("IC2_CLIENT_PASS equipment");
                }
            } catch (Throwable error) {
                step=-1;
                System.out.println("IC2_CLIENT_FAIL equipment "+error);
                error.printStackTrace();
            }
            return;
        }
        if (Boolean.getBoolean("ic2.crops")) {
            try {
                if (crops==null) crops=new CropSurvey();
                if (crops.tick(mc)) {
                    step=-1;
                    System.out.println("IC2_CLIENT_PASS crops");
                }
            } catch (Throwable error) {
                step=-1;
                System.out.println("IC2_CLIENT_FAIL crops "+error);
                error.printStackTrace();
            }
            return;
        }
        if (Boolean.getBoolean("ic2.effects")) {
            try {
                if (effects==null) effects=new EffectsSurvey();
                if (effects.tick(mc)) {
                    step=-1;
                    System.out.println("IC2_CLIENT_PASS effects");
                }
            } catch (Throwable error) {
                step=-1;
                System.out.println("IC2_CLIENT_FAIL effects "+error);
                error.printStackTrace();
            }
            return;
        }
        if (Boolean.getBoolean("ic2.terrain")) {
            try {
                if (terrain==null) terrain=new TerrainSurvey();
                if (terrain.tick(mc)) {
                    RecipeViewerProbe.verify();
                    step=-1;
                    System.out.println("IC2_CLIENT_PASS terrain");
                }
            } catch (Throwable error) {
                step=-1;
                System.out.println("IC2_CLIENT_FAIL terrain "+error);
                error.printStackTrace();
            }
            return;
        }
        if (Boolean.getBoolean("ic2.construction")) {
            try {
                if (construction==null) construction=new ConstructionSurvey();
                if (construction.tick(mc)) {
                    step=-1;
                    System.out.println("IC2_CLIENT_PASS construction");
                }
            } catch (Throwable error) {
                step=-1;
                System.out.println("IC2_CLIENT_FAIL construction "+error);
                error.printStackTrace();
            }
            return;
        }
        if (Boolean.getBoolean("ic2.survival")) {
            try {
                if (survival==null) survival=new SurvivalSurvey(mc);
                if (survival.tick()) {
                    step=-1;
                    System.out.println("IC2_CLIENT_PASS survival");
                }
            } catch (Throwable error) {
                step=-1;
                System.out.println("IC2_CLIENT_FAIL survival "+error);
                error.printStackTrace();
            }
            return;
        }
        if (Boolean.getBoolean("ic2.icons")) {
            try {
                if (icons==null) icons=new IconSurvey(mc);
                if (icons.advance(mc)) {
                    step=-1;
                    System.out.println("IC2_CLIENT_PASS rendered 628 icons");
                }
            } catch (Throwable error) {
                System.out.println("IC2_CLIENT_FAIL rendering icons "+error);
                error.printStackTrace();
                step=-1;
            }
            return;
        }
        if (Boolean.getBoolean("ic2.guiSurvey")) {
            try {
                if (survey==null) survey=new GuiSurvey();
                survey.tick(mc);
            } catch (Throwable error) {
                System.out.println("IC2_CLIENT_FAIL GUI survey "+error);
                error.printStackTrace();
                step=-1;
            }
            return;
        }
        if (step==0 && Boolean.getBoolean("ic2.onlyInteractions")) {
            commands(mc,"time set day","weather clear","gamemode survival @a","clear @a",
                    "fill 4 77 5 13 77 14 minecraft:stone","fill 4 78 5 13 82 14 minecraft:air",
                    "tp @a 8.5 78 11.5 180 21");
            step=22;
            interactions=new InteractionProbe();
            sleep=20;
        }
        if (sleep-- > 0) return;
        if (step==22 && interactions!=null) {
            try {
                if (interactions.tick(mc)) {
                    interactions=null;
                    sleep=16;
                    if (Boolean.getBoolean("ic2.onlyInteractions")) {
                        step=-1;
                        System.out.println("IC2_CLIENT_PASS interaction suite");
                    }
                }
            } catch (Throwable error) {
                System.out.println("IC2_CLIENT_FAIL interactions "+error);
                error.printStackTrace();
                step=-1;
            }
            return;
        }
        System.out.println("IC2_CLIENT_STEP "+step);
        sleep=12;
        try {
            switch (step) {
                case 0 -> {
                    commands(mc,"time set day","weather clear","gamemode survival @a","clear @a",
                            "fill 4 77 5 13 77 14 minecraft:stone","fill 4 78 5 13 82 14 minecraft:air",
                            "tp @a 8.5 78 11.5 180 21",
                            "setblock 6 78 8 ic2:generator[facing=south]",
                            "setblock 7 78 8 ic2:insulated_copper_cable",
                            "setblock 8 78 8 ic2:batbox[facing=east]{ic2Energy:12000}",
                            "setblock 9 78 8 ic2:macerator[facing=south]",
                            "item replace block 6 78 8 container.0 with minecraft:coal 8",
                            "item replace entity @a armor.head with ic2:nano_helmet[custom_data={ic2Charge:750000,HudMode:2}]",
                            "item replace entity @a armor.chest with ic2:nano_chestplate[custom_data={ic2Charge:500000}]",
                            "item replace entity @a inventory.0 with minecraft:raw_copper 2",
                            "item replace entity @a inventory.1 with ic2:re_battery");
                    sleep=42;
                }
                case 1 -> {
                    if (playerCount(mc, "minecraft:raw_copper")!=2) throw new IllegalStateException("Missing copper");
                    screenshot(mc,"line");
                }
                case 2 -> open(mc,8);
                case 3 -> {
                    var menu=menu(mc,"batbox");
                    if (menu.slots.size()!=42 || menu.value(0)<=0 || menu.getSlot(39).getItem().isEmpty())
                        throw new IllegalStateException("Invalid BatBox slots or EU");
                    initialMode=menu.value(5);
                    mc.gameMode.handleInventoryButtonClick(menu.containerId,0);
                }
                case 4 -> {
                    var m=menu(mc,"batbox");
                    if (m.value(5)!=(initialMode+1)%7) throw new IllegalStateException("Mode did not sync");
                    mc.gameMode.handleContainerInput(m.containerId,1,0,ContainerInput.QUICK_MOVE,mc.player);
                }
                case 5 -> {
                    var m=menu(mc,"batbox");
                    if (m.machineStack(0).getCount()!=1 || playerCount(mc,"ic2:re_battery")!=0)
                        throw new IllegalStateException("Battery transfer");
                    screenshot(mc,"batbox");
                }
                case 6 -> mc.player.closeContainer();
                case 7 -> open(mc,6);
                case 8 -> {
                    var m=menu(mc,"generator");
                    if(m.value(4)<=0 || m.value(9)<=0) throw new IllegalStateException("Fuel unavailable");
                    screenshot(mc,"generator");
                }
                case 9 -> mc.player.closeContainer();
                case 10 -> open(mc,9);
                case 11 -> {
                    var m=menu(mc,"macerator");
                    mc.gameMode.handleContainerInput(m.containerId,m.slots.size()-36,0,ContainerInput.QUICK_MOVE,mc.player);
                    sleep=70;
                }
                case 12 -> {
                    var m=menu(mc,"macerator");
                    if (m.value(2)<=0 || m.machineStack(0).getCount()!=2 || playerCount(mc,"minecraft:raw_copper")!=0)
                        throw new IllegalStateException("Macerator progress "+m.value(2)+" input "+m.machineStack(0));
                    screenshot(mc,"macerator");
                }
                case 13 -> commands(mc, "setblock 9 78 8 air destroy");
                case 14 -> {
                    if (mc.player.containerMenu!=mc.player.inventoryMenu)
                        throw new IllegalStateException("Stale menu after destruction");
                    commands(mc,"setblock 8 78 8 air","setblock 8 79 8 ic2:nuclear_reactor{ic2Heat:1500,ic2Coolant:6000,ic2HotCoolant:2500}",
                             "item replace block 8 79 8 container.0 with ic2:uranium_fuel_rod",
                             "item replace block 8 79 8 container.1 with ic2:heat_vent");
                    sleep=24;
                }
                case 15 -> {
                    var pos = new BlockPos(8,79,8);
                    mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(
                            Vec3.atCenterOf(pos).add(0,0,.5),Direction.SOUTH,pos,false));
                }
                case 16 -> {
                    checkReactor(mc,3,false);
                    screenshot(mc,"reactor");
                }
                case 17 -> {
                    commands(mc,"setblock 7 79 8 ic2:reactor_chamber","setblock 9 79 8 ic2:reactor_chamber");
                    sleep=26;
                }
                case 18 -> {
                    checkReactor(mc,5,false);
                    commands(mc,"fill 6 77 6 10 81 10 ic2:reactor_vessel outline",
                            "setblock 8 79 10 ic2:reactor_access_hatch","setblock 8 78 8 ic2:reactor_chamber",
                            "setblock 8 80 8 ic2:reactor_chamber","setblock 8 79 7 ic2:reactor_chamber",
                            "setblock 8 79 9 ic2:reactor_chamber");
                    sleep=42;
                }
                case 19 -> {
                    checkReactor(mc,9,true);
                    screenshot(mc,"reactor-fluid");
                }
                case 20 -> {
                    commands(mc,"setblock 8 79 7 air destroy");
                    sleep=32;
                }
                case 21 -> {
                    checkReactor(mc,8,false);
                    mc.player.closeContainer();
                    interactions=new InteractionProbe();
                    sleep=20;
                }
                case 22 -> CreativeProbe.open(mc);
                case 23 -> CreativeProbe.select(mc);
                case 24 -> {
                    CreativeProbe.check(mc);
                    screenshot(mc,"creative");
                    System.out.println("IC2_CLIENT_PASS slots, quick move, mode, fuel, progress, removal, live reactor 3-5-9-8 and fluid transition");
                    step=-1;
                    return;
                }
            }
            step++;
        } catch (Throwable error) {
            System.out.println("IC2_CLIENT_FAIL step "+step+" "+error);
            error.printStackTrace();
            step=-1;
        }
    }
    private static void checkReactor(Minecraft mc, int width, boolean fluid) {
        var menu=mc.player.containerMenu;
        if (!(menu instanceof ic2.port.reactor.ReactorMenu) || menu.slots.size()!=94 || mc.gui.screen()==null)
            throw new IllegalStateException("Reactor did not open: "+menu);
        if (((ic2.port.reactor.ReactorMenu)menu).fluid()!=fluid) throw new IllegalStateException("Wrong cooling mode");
        for(int i=0;i<94;i++) if(menu.getSlot(i).isActive()!=(i>=54 || i%9<width))
            throw new IllegalStateException("Wrong reactor slot "+i+" for "+width+" columns");
        if(!menu.getSlot(0).hasItem() || !menu.getSlot(1).hasItem())
            throw new IllegalStateException("Reactor lost parts");
    }
    private UXProbe() {}
}
