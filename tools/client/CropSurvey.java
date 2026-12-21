package ic2probe;

import ic2.port.crops.Crop;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static ic2probe.UXProbe.commands;
import static ic2probe.UXProbe.screenshot;
import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/** Validate every baked crop sprite, then drive real server interactions and observe client updates. */
final class CropSurvey {
    private static final BlockPos PLOT = new BlockPos(8, 78, 8), MATRON = PLOT.east(2);
    private static final String SEED = "crop_seed_bag[custom_data={owner:\"ic2\",id:\"wheat\",growth:17,gain:8,resistance:31,scan:0}]";
    private int step, delay, retry;
    private IntegerProperty frame;

    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("ic2", path); }
    private static boolean is(ItemStack stack, String item) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id(item));
    }
    private static int value(ItemStack stack, String name) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getIntOr(name, 0);
    }
    private static String give(String item) { return "item replace entity @a weapon.mainhand with ic2:" + item; }
    private static void use(Minecraft mc, BlockPos pos) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0, .5), Direction.SOUTH, pos, false);
        mc.gameMode.useItemOn(mc.player, MAIN_HAND, hit);
    }
    private static void input(Minecraft mc, int index, ContainerInput action) {
        mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId, index, 0, action, mc.player);
    }
    private static int find(Minecraft mc, String name) {
        var menu = mc.player.containerMenu;
        for (int i = 0; i < menu.slots.size(); i++) {
            var slot = menu.getSlot(i);
            if (slot.container == mc.player.getInventory() && is(slot.getItem(), name)) return i;
        }
        return -1;
    }
    private static boolean open(Minecraft mc, String name) {
        return mc.gui.screen() != null && mc.gui.screen().getClass().getSimpleName().equals(name);
    }
    private static int reading(AbstractContainerMenu menu, String field) throws ReflectiveOperationException {
        var method = menu.getClass().getDeclaredMethod(field);
        method.setAccessible(true);
        return (int) method.invoke(menu);
    }

    private void verifyModels(Minecraft mc) {
        var models = mc.getModelManager().getBlockStateModelSet();
        var block = BuiltInRegistries.BLOCK.getOptional(id("crop_stick")).orElseThrow();
        frame = (IntegerProperty) block.getStateDefinition().getProperty("frame");
        var expected = new ArrayList<String>();
        expected.add("stick");
        expected.add("stick_upgraded");
        for (var card : Crop.values()) for (int stage = 1; stage <= card.maxSize; stage++)
            expected.add(card.id() + "_" + stage);
        if (expected.size() != 223 || frame.getPossibleValues().size() != expected.size())
            throw new IllegalStateException("Wrong number of crop frames");
        var random = RandomSource.create(1L);
        for (int i = 0; i < expected.size(); i++) {
            var sprite = id("block/crops/" + expected.get(i));
            var state = block.defaultBlockState().setValue(frame, i);
            var model = models.get(state);
            if (model == models.missingModel() || !model.particleMaterial().sprite().contents().name().equals(sprite))
                throw new IllegalStateException("Expected crop frame " + i + " " + sprite + ", got " + model.particleMaterial());
            var parts = new ArrayList<BlockStateModelPart>();
            model.collectParts(random, parts);
            int quads = 0;
            for (var part : parts) for (var quad : part.getQuads(null)) {
                if (!sprite.equals(quad.materialInfo().sprite().contents().name()))
                    throw new IllegalStateException("Wrong face in " + sprite);
                quads++;
            }
            if (quads != 8) throw new IllegalStateException(sprite + " expected four two-sided planes, got " + quads + " faces");
        }
        System.out.println("IC2_CROP_MODELS " + expected.size());
    }

    private int stage(Minecraft mc, BlockPos pos) {
        var state = mc.level.getBlockState(pos);
        return state.hasProperty(frame) ? state.getValue(frame) : -1;
    }
    private boolean step(Minecraft mc) throws Exception {
        var player = mc.player;
        var hand = player.getMainHandItem();
        var menu = player.containerMenu;
        switch (step) {
            case 0 -> {
                verifyModels(mc);
                commands(mc, "time set noon", "weather clear", "gamemode survival @a", "clear @a",
                        "fill 1 78 1 15 87 15 air", "fill 1 77 1 15 77 15 smooth_stone",
                        "fill 5 77 8 9 77 8 farmland[moisture=7]", "tp @a 8.5 78 11.5 180 19",
                        "setblock 5 78 8 ic2:crop_stick{crop:\"ferru\",size:4}",
                        "setblock 6 78 8 ic2:crop_stick{cropOwner:\"ic2\",cropId:\"reed\",currentSize:3b}",
                        "setblock 7 78 8 ic2:crop_stick{herbicide:100}",
                        "setblock 8 78 8 ic2:crop_stick{herbicide:100}",
                        "setblock 9 78 8 ic2:crop_stick{crop:\"redwheat\",size:7}",
                        "setblock 9 78 7 redstone_lamp", give("crop_stick"));
            }
            case 1 -> {
                var lamp = mc.level.getBlockState(PLOT.east().north());
                if (!is(hand, "crop_stick") || stage(mc, PLOT) != 0 || stage(mc, PLOT.west()) != 0
                        || stage(mc, PLOT.west(2)) != Crop.REED.frame(3) || stage(mc, PLOT.east()) != Crop.REDWHEAT.frame(7)
                        || !lamp.hasProperty(LIT) || !lamp.getValue(LIT)) return false;
                use(mc, PLOT.west());
            }
            case 2 -> {
                if (!hand.isEmpty() || stage(mc, PLOT.west()) != 1) return false;
                commands(mc, give(SEED));
            }
            case 3 -> {
                if (!is(hand, "crop_seed_bag")) return false;
                use(mc, PLOT);
            }
            case 4 -> {
                if (!hand.isEmpty() || stage(mc, PLOT) != Crop.WHEAT.frame(1)) return false;
                screenshot(mc, "crop-planting");
                commands(mc, give("water_cell"));
            }
            case 5 -> {
                if (!is(hand, "water_cell")) return false;
                use(mc, PLOT);
            }
            case 6 -> {
                if (!is(hand, "partial_water_cell") || value(hand, "ic2CropMb") != 800) return false;
                player.getInventory().setSelectedSlot((player.getInventory().getSelectedSlot() + 1) % 9);
                commands(mc, "setblock 10 78 8 ic2:cropmatron{eu:5000,weedEx:1375}");
            }
            case 7, 10 -> {
                if (!hand.isEmpty() || mc.gui.screen() != null
                        || !BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(MATRON).getBlock()).equals(id("cropmatron")))
                    return false;
                use(mc, MATRON);
            }
            case 8 -> {
                if (!open(mc, "FarmScreen")) return false;
                int slot = find(mc, "partial_water_cell");
                if (slot < 0 || reading(menu, "water") != 0 || reading(menu, "herbicide") != 1375) return false;
                input(mc, slot, ContainerInput.QUICK_MOVE);
            }
            case 9, 11 -> {
                if (!open(mc, "FarmScreen") || reading(menu, "water") != 800 || reading(menu, "herbicide") != 1375
                        || !is(menu.getSlot(47).getItem(), "fluid_cell") || menu.getSlot(46).hasItem()
                        || find(mc, "partial_water_cell") != -1) return false;
                int energy = reading(menu, "energy");
                if (energy <= 4900 || energy > 5000) throw new IllegalStateException("Farm energy " + energy);
                if (step == 11) screenshot(mc, "crop-matron");
                player.closeContainer();
            }
            case 12 -> {
                if (mc.gui.screen() != null) return false;
                commands(mc, "clear @a", give("cropnalyzer[custom_data={ic2Charge:10000}]"),
                        "item replace entity @a inventory.0 with ic2:" + SEED);
            }
            case 13, 20 -> {
                if (mc.gui.screen() != null || !is(hand, "cropnalyzer")) return false;
                mc.gameMode.useItem(player, MAIN_HAND);
            }
            case 14 -> {
                if (!open(mc, "AnalyzerScreen")) return false;
                int slot = find(mc, "crop_seed_bag");
                if (slot < 0) return false;
                input(mc, slot, ContainerInput.QUICK_MOVE);
            }
            case 15, 16, 17, 18, 21 -> {
                if (!open(mc, "AnalyzerScreen")) return false;
                int scan = Math.min(4, step - 14);
                var seed = menu.getSlot(1).getItem();
                if (!is(seed, "crop_seed_bag") || value(seed, "scan") != scan || menu.getSlot(0).hasItem()
                        || !menu.getCarried().isEmpty() || value(hand, "ic2Charge") != new int[]{0,9990,9900,9000,0}[scan])
                    return false;
                if (value(seed, "growth") != 17 || value(seed, "gain") != 8 || value(seed, "resistance") != 31)
                    throw new IllegalStateException("Analysis changed the seed");
                if (step == 15 || step == 21) screenshot(mc, "crop-analysis-" + scan);
                if (scan < 4) {
                    input(mc, 1, ContainerInput.PICKUP);
                    input(mc, 0, ContainerInput.PICKUP);
                }
            }
            case 19, 22 -> player.closeContainer();
            default -> throw new IllegalStateException("Crop survey step " + step);
        }
        return true;
    }

    boolean tick(Minecraft mc) throws Exception {
        if (delay > 0) { delay--; return false; }
        if (++retry > 100) throw new IllegalStateException("Crop step " + step + " " + mc.gui.screen()
                + " hand=" + mc.player.getMainHandItem() + " menu=" + mc.player.containerMenu
                + " frame=" + stage(mc, PLOT) + " charge=" + value(mc.player.getMainHandItem(), "ic2Charge"));
        if (!step(mc)) return false;
        System.out.println("IC2_CROP_STEP " + step);
        delay = step == 0 ? 22 : 8;
        retry = 0;
        return ++step == 23;
    }
}
