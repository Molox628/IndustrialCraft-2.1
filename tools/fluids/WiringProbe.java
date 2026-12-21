package ic2test.cells;

import com.mojang.authlib.GameProfile;
import dev.architectury.event.events.common.BlockEvent;
import dev.architectury.event.events.common.InteractionEvent;
import ic2.api.transport.FluidPort;
import ic2.port.energy.WireEntity;
import ic2.port.transport.TransportContent;
import java.util.UUID;
import ic2.port.materials.Obscuration;
import ic2.port.materials.WallEntity;
import ic2.port.materials.ConstructionWall;
import ic2.port.rotors.RotorEntity;
import ic2.port.energy.EnergizedItem;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.InteractionHand.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;

/** Server-side survival interactions, transfer permissions and dynamic shapes on both loaders. */
final class WiringProbe extends Player {
    private static final BlockPos POS = new BlockPos(6, 211, 6);
    private static final AABB AREA = new AABB(POS).inflate(1);
    private final ServerLevel world;
    private GameType mode = GameType.SURVIVAL;
    private String readout = "";
    @Override public void sendOverlayMessage(Component message) {
        readout = message.getContents() instanceof TranslatableContents line ? line.getKey() : message.getString();
    }

    private WiringProbe(ServerLevel level) {
        super(level, new GameProfile(UUID.randomUUID(), "CableTester"));
        world = level;
        setPos(6.5, 210, 4.5);
    }
    @Override public GameType gameMode() { return mode; }
    static void verify(ServerLevel world) {
        check(world.isEmptyBlock(POS), "site occupied");
        for (Direction side : Direction.values()) check(world.isEmptyBlock(POS.relative(side)), "neighbour occupied");
        var probe = new WiringProbe(world);
        check(world.getEntitiesOfClass(ItemEntity.class,AREA).isEmpty(), "item at site");
        try {
            probe.obscurator();
            probe.obscuratorCharge();
            probe.windMeter();
            probe.cable();
            probe.offhandPaint();
            probe.autoRefill();
            probe.pipe();
        } finally {
            for (Direction side : Direction.values()) world.removeBlock(POS.relative(side), false);
            world.removeBlock(POS,false);
            world.getEntitiesOfClass(ItemEntity.class,AREA).forEach(ItemEntity::discard);
        }
    }

    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError("Wiring: " + detail);
    }
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("ic2", name); }
    private static ItemStack item(String name, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(id(name)).orElseThrow(), count);
    }
    private static BlockState block(String name) {
        return BuiltInRegistries.BLOCK.getOptional(id(name)).orElseThrow().defaultBlockState();
    }
    private BlockState state() { return world.getBlockState(POS); }
    private boolean connected(Direction face) { return state().getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(face)); }
    private WireEntity wire() { return (WireEntity) world.getBlockEntity(POS); }
    private static BlockHitResult hit(Direction side) {
        var point = Vec3.atCenterOf(POS).add(side.getStepX() * .5, side.getStepY() * .5, side.getStepZ() * .5);
        return new BlockHitResult(point,side,POS,false);
    }
    private boolean use(InteractionHand hand, Direction side) {
        return state().useItemOn(getItemInHand(hand), world, this, hand, hit(side)).consumesAction();
    }
    private int drops(String name) {
        return world.getEntitiesOfClass(ItemEntity.class,AREA).stream().map(ItemEntity::getItem)
                .filter(stack -> stack.is(item(name,1).getItem())).mapToInt(ItemStack::getCount).sum();
    }
    private void obscurator() {
        var event = InteractionEvent.RIGHT_CLICK_BLOCK.invoker();
        var tool = item("obscurator", 1);
        CustomData.update(DataComponents.CUSTOM_DATA, tool, tag -> {
            tag.putInt("ic2Charge", 35_000);
            tag.putInt("ic2Surface", 4);
        });
        setItemInHand(OFF_HAND, tool);
        var brick = Obscuration.Sample.read(tool);
        check(brick != null && brick.state().is(Blocks.BRICKS), "legacy tool material");
        var plain = ConstructionWall.paint(block("wall"), DyeColor.BLUE);
        var walls = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK, id("walls"));
        world.setBlockAndUpdate(POS, plain);
        check(!state().hasBlockEntity() && world.getBlockEntity(POS) == null && state().is(walls)
                && PistonBaseBlock.isPushable(state(), world, POS, NORTH, false, NORTH), "plain wall must move");
        check(BuiltInRegistries.ITEM.getOptional(id("printed_wall")).isEmpty(), "tile exposed as item");
        for (var side : Direction.values()) {
            var sample = new Obscuration.Sample(Blocks.OAK_LOG.defaultBlockState(), side, java.util.List.of(-1));
            sample.write(tool);
            int before = EnergizedItem.charge(tool);
            check(event.click(this, OFF_HAND, POS, side).isTrue()
                    && world.getBlockEntity(POS) instanceof WallEntity wall
                    && sample.equals(wall.skins().sides().get(side))
                    && EnergizedItem.charge(tool) == before - 5000, "print " + side);
            event.click(this, OFF_HAND, POS, side);
            check(EnergizedItem.charge(tool) == before - 5000, "repeat " + side);
        }
        var wall = (WallEntity)world.getBlockEntity(POS);
        check(state().is(walls) && state().is(block("printed_wall").getBlock())
                && !PistonBaseBlock.isPushable(state(), world, POS, NORTH, false, NORTH)
                && state().is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE)
                && state().getDestroySpeed(world, POS) == plain.getDestroySpeed(world, POS)
                && state().requiresCorrectToolForDrops() == plain.requiresCorrectToolForDrops()
                && state().getBlock().getExplosionResistance() == plain.getBlock().getExplosionResistance()
                && state().getBlock().getLootTable().equals(plain.getBlock().getLootTable()), "printed wall properties");
        for (boolean control : new boolean[] {false, true}) {
            var picked = state().getCloneItemStack(world, POS, control);
            if (control) {
                var out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(
                        net.minecraft.util.ProblemReporter.DISCARDING, world.registryAccess());
                wall.saveCustomOnly(out);
                wall.removeComponentsFromTag(out);
                net.minecraft.world.item.BlockItem.setBlockEntityData(picked, wall.getType(), out);
                picked.applyComponents(wall.collectComponents());
            }
            check(ItemStack.matches(picked, ConstructionWall.stack("blue")), "pick-block " + control + " " + picked);
        }
        setItemInHand(MAIN_HAND, item("painter_red", 1));
        check(getMainHandItem().useOn(new UseOnContext(this, MAIN_HAND, hit(SOUTH))).consumesAction()
                && ItemStack.matches(state().getCloneItemStack(world, POS, false), ConstructionWall.stack("red"))
                && world.getBlockEntity(POS) == wall && wall.skins().sides().size() == 6, "repaint lost faces");
        setItemInHand(MAIN_HAND, ItemStack.EMPTY);
        var saved = wall.saveWithoutMetadata(world.registryAccess());
        var display = wall.getUpdateTag(world.registryAccess());
        check(display.size() == 1 && display.contains("ic2Faces") && saved.getCompoundOrEmpty("ic2Faces").size() == 6,
                "render data limited to surfaces " + display);
        var restored = new WallEntity(POS, state());
        restored.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(
                net.minecraft.util.ProblemReporter.DISCARDING, world.registryAccess(), saved));
        check(restored.skins().sides().equals(wall.skins().sides()), "wall persistence");
        var damaged = saved.copy();
        damaged.getCompoundOrEmpty("ic2Faces").getCompoundOrEmpty("west")
                .putString("state", "missing_addon:panel");
        restored.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(
                net.minecraft.util.ProblemReporter.DISCARDING, world.registryAccess(), damaged));
        check(restored.skins().sides().size() == 5 && !restored.skins().sides().containsKey(WEST),
                "only the missing add-on face is dropped " + damaged + " " + restored.skins().sides());
        brick.write(tool);
        event.click(this, OFF_HAND, POS, NORTH);
        check(wall.skins().sides().size() == 6 && brick.equals(wall.skins().sides().get(NORTH))
                && EnergizedItem.charge(tool) == 0, "replace a single face");
        event.click(this, OFF_HAND, POS, SOUTH);
        check(!brick.equals(wall.skins().sides().get(SOUTH)), "no free print");
        setItemInHand(OFF_HAND, ItemStack.EMPTY);
        world.setBlockAndUpdate(POS, block("wall"));
        check(wall.isRemoved() && world.getBlockEntity(POS) == null, "no print after re-placement");
        var surface = (net.minecraft.world.level.block.state.properties.IntegerProperty)
                plain.getBlock().getStateDefinition().getProperty("surface");
        var legacy = plain.setValue(surface, 4);
        world.setBlockAndUpdate(POS, legacy);
        CustomData.update(DataComponents.CUSTOM_DATA, tool, tag -> tag.putInt("ic2Charge", 5000));
        setItemInHand(OFF_HAND, tool);
        check(PistonBaseBlock.isPushable(legacy, world, POS, NORTH, false, NORTH)
                && event.click(this, OFF_HAND, POS, EAST).isTrue()
                && state() == block("printed_wall").getBlock().withPropertiesOf(legacy)
                && world.getBlockEntity(POS) instanceof WallEntity printed
                && printed.skins().sides().equals(java.util.Map.of(EAST, brick))
                && EnergizedItem.charge(tool) == 0, "preserve legacy material and colour on the other five faces");
        world.setBlockAndUpdate(POS, block("foam"));
        setItemInHand(OFF_HAND, new ItemStack(Items.SAND));
        check(use(OFF_HAND, NORTH) && state().equals(ConstructionWall.paint(block("wall"), DyeColor.LIGHT_GRAY))
                && world.getBlockEntity(POS) == null, "light gray cured foam without a tile");
        setItemInHand(OFF_HAND,ItemStack.EMPTY);
        world.removeBlock(POS, false);
    }

    private void obscuratorCharge() {
        var event = InteractionEvent.RIGHT_CLICK_BLOCK.invoker();
        var tool = item("obscurator", 1);
        var pack = item("advanced_batpack", 1);
        var low = item("batpack", 1);
        EnergizedItem.addCraftingCharge(pack, 140_000);
        EnergizedItem.addCraftingCharge(low, 60_000);
        EnergizedItem.addCraftingCharge(tool, 4999);
        new Obscuration.Sample(Blocks.BRICKS.defaultBlockState(), NORTH, java.util.List.of(-1)).write(tool);
        setItemInHand(OFF_HAND, tool);
        setItemSlot(EquipmentSlot.CHEST, pack);
        world.setBlockAndUpdate(POS, block("wall"));
        for (var game : java.util.List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
            mode = game;
            event.click(this, OFF_HAND, POS, NORTH);
            check(state() == block("wall") && EnergizedItem.charge(tool) == 4999 && EnergizedItem.charge(pack) == 140_000,
                    "insufficient charge in " + game);
        }
        EnergizedItem.addCraftingCharge(tool, 1);
        check(event.click(this, OFF_HAND, POS, NORTH).isTrue() && world.getBlockEntity(POS) instanceof WallEntity
                && EnergizedItem.charge(tool) == 5000 && EnergizedItem.charge(pack) == 140_000, "creative charge");
        mode = GameType.SURVIVAL;
        event.click(this, OFF_HAND, POS, NORTH);
        check(EnergizedItem.charge(tool) == 5000 && EnergizedItem.charge(pack) == 140_000, "repeat drew from pack");
        event.click(this, OFF_HAND, POS, UP);
        check(EnergizedItem.charge(tool) == 100_000 && EnergizedItem.charge(pack) == 40_000, "advanced pack accounting");
        setItemSlot(EquipmentSlot.CHEST, low);
        event.click(this, OFF_HAND, POS, WEST);
        check(EnergizedItem.charge(tool) == 95_000 && EnergizedItem.charge(low) == 60_000, "incompatible tier");
        setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        setItemInHand(OFF_HAND, ItemStack.EMPTY);
        world.removeBlock(POS, false);
    }

    private <T extends BlockEntity> void tick(BlockEntityType<T> type) {
        state().getTicker(world, type).tick(world, POS, state(), type.getBlockEntity(world, POS));
    }
    private void sampleRotor(RotorEntity rotor) {
        rotor.setItem(0, ItemStack.EMPTY);
        tick(rotor.getType());
        rotor.setItem(0, item("rotor_wood", 1));
        tick(rotor.getType());
    }
    private void windMeter() {
        var meter = item("wind_meter", 1);
        var event = InteractionEvent.RIGHT_CLICK_BLOCK.invoker();
        EnergizedItem.addCraftingCharge(meter, 200);
        setItemInHand(MAIN_HAND, meter);
        world.setBlockAndUpdate(POS, block("wind_kinetic_generator"));
        var rotor = (RotorEntity)world.getBlockEntity(POS);
        event.click(this, MAIN_HAND, POS, SOUTH);
        check(readout.equals("ic2.wind_meter.info.rotor.none") && EnergizedItem.charge(meter) == 200, "missing rotor");
        world.setBlockAndUpdate(POS.north(), Blocks.STONE.defaultBlockState());
        sampleRotor(rotor);
        event.click(this, MAIN_HAND, POS, SOUTH);
        check(readout.equals("ic2.wind_meter.info.rotor.blocked") && EnergizedItem.charge(meter) == 200, "rotor plane");
        world.removeBlock(POS.north(), false);
        world.setBlockAndUpdate(POS.south(), block("wind_kinetic_generator"));
        sampleRotor(rotor);
        event.click(this, MAIN_HAND, POS, SOUTH);
        check(readout.equals("ic2.wind_meter.info.blocked") && rotor.windReading().distance() == 15
                && EnergizedItem.charge(meter) == 150, "overlapping windmills " + readout);
        world.removeBlock(POS.south(), false);
        sampleRotor(rotor);
        event.click(this, MAIN_HAND, POS, SOUTH);
        check((readout.equals("ic2.wind_meter.info.effective") || readout.equals("ic2.wind_meter.info.obstructed"))
                && EnergizedItem.charge(meter) == 100, "rotor reading " + readout);
        rotor.setItem(0, ItemStack.EMPTY);
        world.setBlockAndUpdate(POS, block("wind_generator"));
        event.click(this, MAIN_HAND, POS, SOUTH);
        check(EnergizedItem.charge(meter) == 50, "wind generator reading");
        mode = GameType.CREATIVE;
        meter.getItem().use(world, this, MAIN_HAND);
        check(EnergizedItem.charge(meter) == 50 && readout.equals("ic2.wind_meter.info"), "creative anemometer");
        mode = GameType.SURVIVAL;
        meter.getItem().use(world, this, MAIN_HAND);
        check(EnergizedItem.charge(meter) == 0 && readout.equals("ic2.wind_meter.info"), "ambient wind");
        check(!meter.getItem().use(world, this, MAIN_HAND).consumesAction(), "empty anemometer");
        setItemInHand(MAIN_HAND, ItemStack.EMPTY);
        world.removeBlock(POS, false);
    }

    private void cable() {
        world.setBlockAndUpdate(POS,block("gold_cable"));
        world.setBlockAndUpdate(POS.north(),block("luminator_flat").setValue(FACING,NORTH));
        world.setBlockAndUpdate(POS.east(),block("bronze_tank"));
        world.setBlockAndUpdate(POS.west(),block("macerator"));
        check(connected(NORTH) && connected(WEST) && !connected(EAST),"lamp, consumer and fluid tank faces");
        var tool = item("cutter",1);
        setItemInHand(OFF_HAND,tool);
        use(OFF_HAND,SOUTH);
        check(wire().cable().insulation() == 0 && tool.getDamageValue() == 0,"free insulation");
        var rubber = item("rubber",3);
        getInventory().setItem(4,rubber);
        check(use(OFF_HAND,SOUTH) && use(OFF_HAND,SOUTH),"insulate from offhand");
        use(OFF_HAND,SOUTH);
        check(rubber.getCount() == 1 && tool.getDamageValue() == 2 && wire().cable().insulation()==2, "gold cap");
        var red = item("painter_red",1);
        setItemInHand(MAIN_HAND,red);
        check(red.useOn(new UseOnContext(this,MAIN_HAND,hit(SOUTH))).consumesAction(),"paint conductor");
        check(wire().cable().color().id().equals("red"),"red wire");
        var foam = item("foam",2);
        setItemInHand(MAIN_HAND,foam);
        check(use(MAIN_HAND,SOUTH) && foam.getCount()==1 && !wire().foam(),"soft layer once");
        check(wire().isFoamed() && !wire().hardened() && state().getShape(world,POS).bounds().getYsize()==1
                && state().getCollisionShape(world,POS).bounds().getYsize() < 1,"wet shape and collision");
        var sand = new ItemStack(Items.SAND,2);
        setItemInHand(MAIN_HAND,sand);
        check(use(MAIN_HAND,SOUTH) && sand.getCount()==1 && wire().hardened()
                && wire().getUpdateTag(world.registryAccess()).getIntOr("ic2FoamColor",-1)==DyeColor.LIGHT_GRAY.ordinal()
                && state().getCollisionShape(world,POS).bounds().getYsize()==1,"sand hardening");
        var blue = item("painter_blue",1);
        setItemInHand(MAIN_HAND,blue);
        check(blue.useOn(new UseOnContext(this,MAIN_HAND,hit(SOUTH))).consumesAction()
                && wire().getUpdateTag(world.registryAccess()).getIntOr("ic2FoamColor",-1)==DyeColor.BLUE.ordinal()
                && wire().cable().color().id().equals("red"),"separate shell paint");
        check(wire().applySurface(1) && !wire().applySurface(1) && !wire().applySurface(-1),"obscurator bounds");
        var print = new Obscuration.Sample(Blocks.OAK_LOG.defaultBlockState(), UP, java.util.List.of(-1));
        check(wire().print(EAST, print) && !wire().print(EAST, print), "cable individual side");
        state().attack(world,POS,this);
        check(tool.getDamageValue()==5 && drops("rubber")==1 && wire().cable().insulation()==1
                && wire().cable().color().id().equals("red") && wire().hardened()
                && print.equals(wire().skins().sides().get(EAST))
                && wire().getUpdateTag(world.registryAccess()).getIntOr("ic2Surface",0)==1,"offhand strip");
        setItemInHand(OFF_HAND,ItemStack.EMPTY);
        setItemInHand(MAIN_HAND,tool);
        state().attack(world,POS,this);
        state().attack(world,POS,this);
        check(tool.getDamageValue()==8 && drops("rubber")==2 && wire().cable().insulation()==0
                && wire().cable().color().id().equals("black") && wire().hardened(),"main hand strip and colour reset");
        setItemInHand(MAIN_HAND, red);
        check(red.useOn(new UseOnContext(this,MAIN_HAND,hit(SOUTH))).consumesAction()
                && wire().skins().empty() && wire().getUpdateTag(world.registryAccess()).getIntOr("ic2Surface",0)==0
                && wire().print(WEST, print), "cable repaint and new face");
        setItemInHand(MAIN_HAND, tool);
        var conductor = wire();
        var viewer = new HandheldProbe.Viewer(world);
        viewer.setPos(6.5,210,4.5);
        var event = BlockEvent.BREAK.invoker();
        check(event.breakBlock(world,POS,state(),viewer).isFalse() && conductor == wire() && !wire().isFoamed() && wire().skins().empty()
                && connected(WEST) && connected(NORTH),"remove shell without replacing conductor");
        check(!event.breakBlock(world,POS,state(),viewer).isFalse(),"bare cable may break");
        for (Direction side : Direction.values()) world.removeBlock(POS.relative(side),false);
        world.removeBlock(POS,false);
    }

    private void offhandPaint() {
        var stack = item("insulated_copper_cable",2);
        var paint = item("painter_lime",1);
        setItemInHand(MAIN_HAND,stack);
        setItemInHand(OFF_HAND,paint);
        world.setBlockAndUpdate(POS.below(),Blocks.STONE.defaultBlockState());
        var floor = new BlockHitResult(Vec3.atBottomCenterOf(POS),UP,POS.below(),false);
        check(stack.useOn(new UseOnContext(this,MAIN_HAND,floor)).consumesAction()
                && stack.getCount()==1 && wire().cable().color().id().equals("lime")
                && paint.getDamageValue()==1,"paint while placing");
        world.removeBlock(POS,false);
        world.removeBlock(POS.below(),false);
    }

    private void autoRefill() {
        var colors=net.minecraft.world.item.DyeColor.values();
        int runs=0;
        for (var shade:colors) {
            String id=shade.getSerializedName();
            var dye=BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(id+"_dye")).orElseThrow();
            var legacy=switch(shade) {
                case BLACK -> Items.INK_SAC;
                case BLUE -> Items.LAPIS_LAZULI;
                case BROWN -> Items.COCOA_BEANS;
                case WHITE -> Items.BONE_MEAL;
                default -> null;
            };
            for (var refill:legacy==null ? java.util.List.of(dye) : java.util.List.of(dye,legacy)) {
                world.setBlockAndUpdate(POS,(shade==DyeColor.WHITE ? Blocks.WOOL.red() : Blocks.WOOL.white()).defaultBlockState());
                var roller=item("painter_"+id,1);
                roller.setDamageValue(31);
                CustomData.update(DataComponents.CUSTOM_DATA,roller,tag -> tag.putBoolean("autoRefill",true));
                setItemInHand(MAIN_HAND,roller);
                var dyes=new ItemStack(refill,2);
                getInventory().setItem(6,dyes);
                check(roller.useOn(new UseOnContext(this,MAIN_HAND,hit(SOUTH))).consumesAction(),"paint "+id);
                check(roller==getMainHandItem() && roller.getDamageValue()==0 && dyes.getCount()==1,"dye accounting "+refill);
                check(!roller.useOn(new UseOnContext(this,MAIN_HAND,hit(SOUTH))).consumesAction()
                        && roller.getDamageValue()==0 && dyes.getCount()==1,"no second paint "+id);
                runs++;
            }
        }
        setItemInHand(MAIN_HAND,ItemStack.EMPTY);
        getInventory().setItem(6,ItemStack.EMPTY);
        world.removeBlock(POS,false);
        check(runs==20,"refill sample count");
        System.out.println("IC2_ROLLER_REFILLS 16 dyes, 4 legacy materials, no consumption on repeated use");
    }

    private void pipe() {
        world.setBlockAndUpdate(POS,block("steel_pipe_small"));
        world.setBlockAndUpdate(POS.west(),block("macerator"));
        world.setBlockAndUpdate(POS.east(),block("bronze_tank"));
        world.setBlockAndUpdate(POS.north(),Blocks.CHEST.defaultBlockState());
        check(!connected(WEST) && connected(EAST) && !connected(NORTH),"invalid fluid connections");
        var wrench = item("wrench_new",1);
        check(TransportContent.canTargetPipe(world,POS,EAST,wrench)
                && !TransportContent.canTargetPipe(world,POS,WEST,wrench)
                && !TransportContent.canTargetPipe(world,POS,NORTH,wrench),"wrench preview");
        var pump = item("pump_lv_cover",7);
        setItemInHand(MAIN_HAND,pump);
        var target = (WorldlyContainer)world.getBlockEntity(POS);
        var port = (FluidPort)target;
        for (Direction face : Direction.values()) {
            check(TransportContent.canTargetPipe(world,POS,face,pump),"free side "+face);
            if (face == UP) {
                setShiftKeyDown(true);
                check(pump.useOn(new UseOnContext(this,MAIN_HAND,hit(face))).consumesAction(),"sneak attach");
                setShiftKeyDown(false);
            } else check(use(MAIN_HAND,face),"attach "+face+" count="+pump.getCount()+" slot="+target.getItem(face.ordinal())+" hand="+getItemInHand(MAIN_HAND));
            use(MAIN_HAND,face);
            check(!TransportContent.canTargetPipe(world,POS,face,pump),"occupied side "+face);
            check(target.getItem(face.ordinal()).getCount()==1 && target.getSlotsForFace(face).length==0
                    && TransportContent.open(port,face) && !TransportContent.canDrain(port,face),"one-way "+face);
        }
        check(pump.getCount()==1 && world.getBlockEntity(POS).getUpdateTag(world.registryAccess())
                .getIntOr("ic2PipeCovers",-1)==63,"no duplicate attachments");
        check(state().getCollisionShape(world,POS).bounds().getYsize()==1,"cover bounds");
        check(port.fill("minecraft:water",1000,false)==1000,"pipe charge");
        var cell = item("fluid_cell",1);
        setItemInHand(MAIN_HAND,cell);
        check(!InteractionEvent.RIGHT_CLICK_BLOCK.invoker().click(this,MAIN_HAND,POS,DOWN).isTrue()
                && port.drain("minecraft:water",1000,true)==1000,"cell cannot bypass check valve");
        var crowbar = item("crowbar",1);
        setItemInHand(OFF_HAND,crowbar);
        check(TransportContent.canTargetPipe(world,POS,DOWN,crowbar) && use(OFF_HAND,DOWN)
                && !TransportContent.canTargetPipe(world,POS,DOWN,crowbar),"crowbar");
        use(OFF_HAND,DOWN);
        check(crowbar.getDamageValue()==1 && target.getItem(DOWN.ordinal()).isEmpty()
                && drops("pump_lv_cover")==1 && TransportContent.canDrain(port,DOWN),"exactly one cover dropped");
        world.removeBlock(POS,false);
        check(drops("pump_lv_cover")==6,"block break returns remaining covers once");
    }
}
