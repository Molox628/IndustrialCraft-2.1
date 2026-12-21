package ic2probe;

import ic2.port.IndustrialTab;
import ic2.port.fluids.NativeCells;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** The same 20 by 12 grid as ClientProbe.icons on 1.12.2. Scale 2, including stack decorations. */
final class IconSurvey extends Screen {
    private final List<ItemStack> samples;
    private final List<ItemStack> masked = new ArrayList<>();
    private int frames,page;

    IconSurvey(Minecraft mc) {
        super(Component.literal("IC2 item sample"));
        CreativeModeTabs.tryRebuildTabContents(mc.level.enabledFeatures(),true,mc.level.registryAccess());
        var tab=BuiltInRegistries.CREATIVE_MODE_TAB.getOptional(IndustrialTab.ID).orElseThrow();
        samples=tab.getDisplayItems().stream().map(ItemStack::copy).toList();
        if (samples.size()!=628) throw new IllegalStateException("Unexpected catalog size "+samples.size());
        var tool = samples.get(537);
        if (!BuiltInRegistries.ITEM.getKey(tool.getItem()).equals(Identifier.parse("ic2:obscurator")))
            throw new IllegalStateException("Unexpected charged obscurator");
        var tin = BuiltInRegistries.BLOCK.getOptional(Identifier.parse("ic2:tin_ore")).orElseThrow().defaultBlockState();
        for (int tint : new int[]{-1, 0xff4fd897}) {
            for (var side : Direction.values()) {
                var copy = tool.copy();
                new ic2.port.materials.Obscuration.Sample(tin, side, List.of(tint)).write(copy);
                masked.add(copy);
            }
            masked.add(tool.copy());
        }
        mc.gui.setScreen(this);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        g.fill(0,0,480,300,0xff8b8b8b);
        var entries=page==3 ? masked : samples;
        int columns=page==3 ? 7 : 20;
        for (int cell=0;cell<240;cell++) {
            int index=page==3 ? cell : page*240+cell;
            if (index>=entries.size()) break;
            int x=16+(cell%columns)*22, y=16+(cell/columns)*22;
            var stack=entries.get(index);
            g.item(stack,x,y);
            g.itemDecorations(font,stack,x,y);
        }
        frames++;
    }

    private void tooltips(Minecraft mc) throws java.io.IOException {
        var context=net.minecraft.world.item.Item.TooltipContext.of(mc.level);
        try (var out=java.nio.file.Files.newBufferedWriter(java.nio.file.Path.of("tooltips.tsv"))) {
            out.write("index\tmode\tline\ttext\n");
            for(int i=0;i<samples.size();i++) for(boolean advanced:new boolean[]{false,true}) {
                var stack=samples.get(i).copy();
                var lines=stack.getTooltipLines(context,mc.player,advanced ? net.minecraft.world.item.TooltipFlag.ADVANCED
                        : net.minecraft.world.item.TooltipFlag.NORMAL);
                if(lines.isEmpty()) throw new AssertionError("Empty tooltip "+i);
                for(int n=0;n<lines.size();n++) {
                    String text=net.minecraft.ChatFormatting.stripFormatting(lines.get(n).getString());
                    out.write(i+"\t"+(advanced ? "advanced" : "normal")+"\t"+n+"\t"
                            +text.replace('\t',' ').replace('\n',' ').replace('\r',' ')+"\n");
                }
            }
        }
        System.out.println("IC2_TOOLTIPS_PASS "+samples.size()*2);
    }

    boolean advance(Minecraft mc) {
        if (frames<12 || mc.gui.screen()!=this) return false;
        UXProbe.screenshot(mc,page==3 ? "obscurator" : "icons-"+page);
        frames=0;
        if (++page<=3) return false;
        VisualModels.verify(mc);
        try { HandPoses.capture(mc, samples); tooltips(mc); }
        catch (Exception failure) { throw new IllegalStateException("Cannot capture hand transforms or tooltips", failure); }
        return true;
    }
}

/** Exercise the client's baked geometry, including sides that the inventory camera never sees. */
final class VisualModels {
    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("ic2", path); }

    static void verify(Minecraft mc) {
        var models = mc.getModelManager().getBlockStateModelSet();
        int states = 0;
        for (var name : List.of("coke_kiln", "coke_kiln_hatch", "coke_kiln_grate", "electrolyzer",
                "industrial_workbench", "mining_pipe", "iron_fence")) {
            var block = BuiltInRegistries.BLOCK.getOptional(id(name)).orElseThrow();
            for (var state : block.getStateDefinition().getPossibleStates()) {
                var model = models.get(state);
                if (model == models.missingModel()) throw new IllegalStateException("Missing model " + state);
                var parts = new ArrayList<BlockStateModelPart>();
                model.collectParts(RandomSource.create(1L), parts);
                var quads = new ArrayList<BakedQuad>();
                for (var part : parts) {
                    quads.addAll(part.getQuads(null));
                    for (var side : Direction.values()) quads.addAll(part.getQuads(side));
                }
                checkGeometry(name, state, quads);
                states++;
            }
        }
        if (states != 82) throw new IllegalStateException("Unexpected model count " + states);
        var cells = List.of("air", "biogas", "biomass", "cf", "coolant", "creosote", "distilled_water", "heavy_water",
                "hot_coolant", "hot_water", "hydrogen", "milk", "oxygen", "pahoehoe_lava", "steam", "superheated_steam",
                "uu_matter", "weed_ex", "lava", "water", "partial_water", "partial_weed_ex");
        int partial = 0, dynamic = 0;
        for (var cell : cells) {
            var stack = new ItemStack(BuiltInRegistries.ITEM.getOptional(id(cell + "_cell")).orElseThrow());
            checkCell(mc, cell, stack);
            if (!cell.startsWith("partial_")) {
                partial += checkPartial(mc, cell, stack);
                dynamic++;
            }
        }
        previews(mc);
        walls(mc);
        System.out.println("IC2_HAND_LAYERS_PASS 410 animated cells and 130 sampled tool views");
        System.out.println("IC2_VISUAL_MODELS_PASS states=" + states + " cells=" + cells.size()
                + " partial=" + partial + " dynamic=" + dynamic);
    }

    private static void walls(Minecraft mc) {
        var plain = BuiltInRegistries.BLOCK.getOptional(id("wall")).orElseThrow();
        var printed = BuiltInRegistries.BLOCK.getOptional(id("printed_wall")).orElseThrow();
        var models = mc.getModelManager().getBlockStateModelSet();
        int pairs = 0;
        for (var state : plain.getStateDefinition().getPossibleStates()) {
            var converted = printed.withPropertiesOf(state);
            if (models.get(state) == models.missingModel() || models.get(converted) == models.missingModel())
                throw new IllegalStateException("Missing wall model " + state);
            var first = new ArrayList<BlockStateModelPart>();
            var second = new ArrayList<BlockStateModelPart>();
            models.get(state).collectParts(RandomSource.create(0), first);
            models.get(converted).collectParts(RandomSource.create(0), second);
            for (var side : Direction.values()) {
                var a = sideSprite(first, side);
                if (a == null || !a.equals(sideSprite(second, side)))
                    throw new IllegalStateException("Different base on printed wall " + state + " " + side);
            }
            pairs++;
        }
        if (pairs != 16 * 13 || printed.getStateDefinition().getPossibleStates().size() != pairs)
            throw new IllegalStateException("Unexpected wall count " + pairs);
        System.out.println("IC2_PRINTED_MODELS_PASS pairs=" + pairs + " faces=" + (pairs * 6));
    }

    private static Identifier sideSprite(List<BlockStateModelPart> parts, Direction side) {
        for (var part : parts) for (var quad : part.getQuads(side)) {
            if (quad.direction() == side) return quad.materialInfo().sprite().contents().name();
        }
        return null;
    }

    private static void previews(Minecraft mc) {
        var machine = BuiltInRegistries.BLOCK.getOptional(id("electrolyzer")).orElseThrow()
                .defaultBlockState().setValue(LIT, true);
        var rubber = BuiltInRegistries.BLOCK.getOptional(id("rubber_leaves")).orElseThrow().defaultBlockState();
        for (var side : Direction.values()) {
            preview(mc, Blocks.OAK_LOG.defaultBlockState(), side, "minecraft:block/" +
                    (side.getAxis() == Direction.Axis.Y ? "oak_log_top" : "oak_log"));
            preview(mc, rubber, side, "minecraft:block/birch_leaves");
            preview(mc, machine, side, "ic2:block/electrolyzer_" +
                    (side == Direction.UP ? "top" : side == Direction.DOWN ? "bottom" : "sides_active"));
            var grass = Blocks.GRASS_BLOCK.defaultBlockState();
            if (side == Direction.UP) preview(mc, grass, side, "minecraft:block/grass_block_top");
            else if (side == Direction.DOWN) preview(mc, grass, side, "minecraft:block/dirt");
            else preview(mc, grass, side, "minecraft:block/grass_block_side","minecraft:block/grass_block_side_overlay");
        }
        preview(mc, Blocks.STONE_SLAB.defaultBlockState(), Direction.SOUTH);
        preview(mc, Blocks.TINTED_GLASS.defaultBlockState(), Direction.UP);
        System.out.println("IC2_OBSCURATOR_MODELS_PASS sides=24 unsupported=2");
    }

    private static final List<ItemDisplayContext> CONTEXTS = List.of(ItemDisplayContext.GUI,
            ItemDisplayContext.FIRST_PERSON_LEFT_HAND, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND,
            ItemDisplayContext.THIRD_PERSON_LEFT_HAND, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND);

    private static void preview(Minecraft mc, BlockState state, Direction side, String... sprites) {
        var tool = new ItemStack(BuiltInRegistries.ITEM.getOptional(id("obscurator")).orElseThrow());
        var colors = java.util.Collections.nCopies(Math.max(1, sprites.length), 0xff608040);
        var sample = new ic2.port.materials.Obscuration.Sample(state, side, colors);
        sample.write(tool);
        if (!sample.equals(ic2.port.materials.Obscuration.Sample.read(tool)))
            throw new IllegalStateException("Lost source state " + sample);
        for (var view : CONTEXTS) {
            var item = new ItemStackRenderState();
            mc.getItemModelResolver().updateForLiving(item, tool, view, mc.player);
            HandPoses.checkLayers(item,tool,view);
            for (int i = 0; i <= sprites.length; i++) {
                var expected = i == 0 ? id("item/obscurator") : Identifier.parse(sprites[i - 1]);
                var actual = item.pickParticleMaterial(new Layer(i, sprites.length + 1));
                if (actual == null || !expected.equals(actual.sprite().contents().name()))
                    throw new IllegalStateException("Obscurator " + state + " " + side + " expected " + expected + ", got " + actual);
            }
        }
    }

    private static void checkGeometry(String name, BlockState state, List<BakedQuad> quads) {
        var faces = EnumSet.noneOf(Direction.class);
        float minX = 1, minZ = 1, maxX = 0, maxZ = 0;
        for (var quad : quads) {
            var face = quad.direction();
            faces.add(face);
            var expected = id("block/" + texture(name, state, face));
            var actual = quad.materialInfo().sprite().contents().name();
            if (!actual.equals(expected)) throw new IllegalStateException(state + " " + face + " expected " + expected + ", got " + actual);
            for (int i = 0; i < 4; i++) {
                var pos = quad.position(i);
                minX = Math.min(minX, pos.x());
                maxX = Math.max(maxX, pos.x());
                minZ = Math.min(minZ, pos.z());
                maxZ = Math.max(maxZ, pos.z());
            }
        }
        if (faces.size() != 6) throw new IllegalStateException(state + " faces " + faces);
        if (name.equals("iron_fence")) {
            if (Math.abs(minX - (state.getValue(WEST) ? 0 : .375f)) > .001
                    || Math.abs(maxX - (state.getValue(EAST) ? 1 : .625f)) > .001
                    || Math.abs(minZ - (state.getValue(NORTH) ? 0 : .375f)) > .001
                    || Math.abs(maxZ - (state.getValue(SOUTH) ? 1 : .625f)) > .001)
                throw new IllegalStateException(state + " bounds " + minX + " " + maxX + " " + minZ + " " + maxZ);
        } else if (quads.size() != 6) throw new IllegalStateException(state + " quads " + quads.size());
    }

    private static String texture(String name, BlockState state, Direction side) {
        if (name.equals("iron_fence")) return "fence_iron";
        if (name.equals("mining_pipe")) {
            var tip = state.getBlock().getStateDefinition().getProperty("tip");
            return Boolean.TRUE.equals(state.getValue(tip)) ? "mining/mining_pipe_tip" : "mining/mining_pipe";
        }
        var front = state.hasProperty(FACING) ? state.getValue(FACING) : state.getValue(HORIZONTAL_FACING);
        if (name.startsWith("coke_kiln")) {
            if (side != front) return "refractory_bricks";
            return name.equals("coke_kiln") && state.getValue(LIT) ? "coke_kiln_active" : name;
        }
        if (side == Direction.UP) return name + "_top";
        if (side == Direction.DOWN) return name + "_bottom";
        if (name.equals("electrolyzer")) return name + (state.getValue(LIT) ? "_sides_active" : "_sides");
        if (side == front) return name + "_front";
        if (side == front.getOpposite()) return name + "_back";
        return name + (side == front.getClockWise() ? "_right" : "_left");
    }

    // pickParticleMaterial indexes the active layers. Select each one deterministically.
    private static final class Layer extends LegacyRandomSource {
        private final int layer, count;
        Layer(int layer) { this(layer, 2); }
        Layer(int layer, int count) { super(0); this.layer = layer; this.count = count; }
        @Override public int nextInt(int bound) {
            if (bound != count) throw new IllegalStateException("Expected " + count + " item layers, got " + bound);
            return layer;
        }
    }

    private static int checkPartial(Minecraft mc, String cell, ItemStack full) {
        var cells = NativeCells.resolve();
        var fluid = cells.contents().get(full.getItem());
        var shell = new ItemStack(cells.empty());
        shell.set(DataComponents.CUSTOM_NAME, Component.literal("Named shell"));
        var tagged = DataComponentPatch.builder().set(DataComponents.CUSTOM_NAME, Component.literal("Tagged fluid")).build();
        for (var patch : List.of(DataComponentPatch.EMPTY, tagged)) {
            var partial = cells.write(shell, fluid, patch, 333);
            var contents = cells.read(partial);
            if (contents == null || contents.amount() != 333 || !contents.matches(fluid, patch)
                    || partial.is(full.getItem()) || partial.is(cells.empty()))
                throw new IllegalStateException("Invalid partial cell " + cell + " " + patch);
            checkCell(mc, cell, partial);
            var drained = cells.write(partial, fluid, patch, 0);
            if (!ItemStack.isSameItemSameComponents(shell, drained))
                throw new IllegalStateException("Model or data leaked on draining " + cell + " " + patch
                        + " " + drained.getComponentsPatch());
        }
        // Simulate a fluid with a sprite but no dedicated whole-bucket item. This table is private
        // to the probe and leaves the game registries and the real NativeCells mapping unchanged.
        var noFixedItems = new NativeCells(cells.empty(), cells.contents(), Map.of());
        var dynamic = noFixedItems.write(shell, fluid, tagged, 377);
        if (!id("universal_cell").equals(dynamic.get(DataComponents.ITEM_MODEL)))
            throw new IllegalStateException("Dynamic cell bypassed the registered model " + cell);
        checkCell(mc, cell, dynamic);
        return 2;
    }

    private static void checkCell(Minecraft mc, String cell, ItemStack stack) {
        String fluid = cell.replace("partial_", "");
        var overlay = switch (fluid) {
            case "lava" -> Identifier.withDefaultNamespace("block/lava_still");
            case "water" -> id("universal_cell").equals(stack.get(DataComponents.ITEM_MODEL))
                    ? Identifier.withDefaultNamespace("block/water_still") : id("block/fluid/distilled_water_still");
            case "cf" -> id("block/fluid/construction_foam_still");
            default -> id("block/fluid/" + fluid + "_still");
        };
        for (var view : CONTEXTS) {
            var item = new ItemStackRenderState();
            mc.getItemModelResolver().updateForLiving(item, stack, view, mc.player);
            HandPoses.checkLayers(item,stack,view);
            for (int layer = 0; layer < 2; layer++) {
                var expected = layer == 0 ? id("item/fluid_cell") : overlay;
                var actual = item.pickParticleMaterial(new Layer(layer));
                if (layer == 1 && (actual == null || !actual.sprite().isAnimated() || !item.isAnimated()))
                    throw new IllegalStateException("Static fluid model "+cell+" in "+view);
                if (actual == null || !actual.sprite().contents().name().equals(expected))
                    throw new IllegalStateException(cell + " expected " + expected + ", got " + actual);
            }
        }
    }
}
