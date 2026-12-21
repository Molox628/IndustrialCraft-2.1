package ic2test.cells;

import com.mojang.authlib.GameProfile;
import dev.architectury.event.events.common.CommandRegistrationEvent;
import dev.architectury.event.events.common.InteractionEvent;
import java.util.UUID;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/** Uses platform item capabilities, the public world interaction and loader-specific test tanks. */
abstract class Probe {
    private static final Component LABEL = Component.literal("IC2 cell transaction test");
    private static final String TYPES = "water lava uu_matter construction_foam coolant creosote hot_coolant "
            + "pahoehoe_lava biomass biogas distilled_water superheated_steam steam hot_water weed_ex "
            + "air hydrogen oxygen heavy_water milk";

    // A real loader storage attached to one test barrel, offered only through its west face.
    static final BlockPos BARREL = new BlockPos(10, 211, 9);
    private long lastLookup = Long.MIN_VALUE;
    private boolean rejectCommit, shortOffer, attempted;

    final boolean offer(BlockPos pos, Direction side, long tick) {
        if (side != Direction.WEST || !BARREL.equals(pos)) return false;
        shortOffer = rejectCommit && tick == lastLookup;
        lastLookup = tick;
        return true;
    }

    // The second lookup in a tick models a source that cannot release the simulated amount anymore.
    final long limit(long requested) {
        if (!shortOffer || requested <= 0) return requested;
        attempted = true;
        return requested - 1;
    }

    abstract long storedMb();
    abstract void prepareStorage(ServerLevel level);

    final void register() {
        RecipePolicyProbe.register();
        ProductionProbe.register();
        ExplosionProbe.register();
        EnergyProbe.register();
        ReactorLinkProbe.register();
        DrillProbe.register();
        TerrainProbe.register();
        CommandRegistrationEvent.EVENT.register((dispatcher,build,selection) ->
                dispatcher.register(Commands.literal("ic2_check_building").executes(context -> {
                    try {
                        ConstructionProbe.verify(context.getSource().getLevel());
                    } catch (RuntimeException | AssertionError e) {
                        e.printStackTrace();
                        context.getSource().sendFailure(Component.literal("IC2 building probe failed "+e));
                        return 0;
                    }
                    context.getSource().sendSuccess(() -> Component.literal("IC2_BUILDING_PASS"),false);
                    return 1;
                })));
        HandheldProbe.register();
        CargoIntegrityProbe.register();
        CargoStorage.register();
        CommandRegistrationEvent.EVENT.register((dispatcher, build, selection) ->
                dispatcher.register(Commands.literal("ic2_probe_storage").executes(context -> {
                    var status = "IC2_STORAGE=" + storedMb() + " reduced=" + attempted;
                    context.getSource().sendSuccess(() -> Component.literal(status), false);
                    if (attempted) rejectCommit = false;
                    return 1;
                })));
        CommandRegistrationEvent.EVENT.register((dispatcher, build, selection) ->
                dispatcher.register(Commands.literal("ic2_check_native_cells").executes(context -> {
                    boolean survey = Probe.class.getResource("screens.tsv") != null;
                    try {
                        verify(context.getSource().getLevel());
                        prepareStorage(context.getSource().getLevel());
                        rejectCommit = shortOffer = attempted = false;
                        CellUseProbe.verify(context.getSource().getLevel(), this);
                        lastLookup = Long.MIN_VALUE;
                        rejectCommit = true;
                        manual(context.getSource().getLevel());
                        if (survey) MiningProbe.verify(context.getSource().getLevel());
                        MiningProbe.verifyAnalyzers(context.getSource().getLevel());
                        ConstructionProbe.verify(context.getSource().getLevel());
                        CropProbe.verify(context.getSource().getLevel());
                        if (survey) GeneratorProbe.verify(context.getSource().getLevel());
                        WiringProbe.verify(context.getSource().getLevel());
                        if (survey) AutomationProbe.verify(context.getSource().getLevel());
                        EquipmentCombatProbe.verify(context.getSource().getLevel());
                        CellSlotProbe.verify(context.getSource().getLevel());
                        AdvancedProbe.verify(context.getSource().getLevel());
                        PartProbe.verify(context.getSource().getLevel());
                        LaserProbe.verify(context.getSource().getLevel());
                        VehiclesProbe.verify(context.getSource().getLevel());
                        CurrentProbe.verify(context.getSource().getLevel());
                        EffectsProbe.verify(context.getSource().getLevel());
                    } catch (RuntimeException | AssertionError e) {
                        e.printStackTrace();
                        context.getSource().sendFailure(Component.literal("IC2 native probe failed: " + e));
                        return 0;
                    }
                    context.getSource().sendSuccess(() -> Component.literal(
                            survey ? "IC2_NATIVE_CELLS_PASS IC2_MENU_SURVEY_PASS" : "IC2_NATIVE_CELLS_PASS"), false);
                    return 1;
                })));
    }

    private static Item item(String name) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("ic2", name)).orElseThrow();
    }

    private void manual(ServerLevel level) {
        Player player = new Player(level, new GameProfile(UUID.randomUUID(), "CellTester")) {
            @Override public GameType gameMode() { return GameType.SURVIVAL; }
        };
        player.setPos(13.5, 210, 8.5);
        player.setXRot(0);
        player.setYRot(0);
        player.setYHeadRot(0);
        var hand = InteractionHand.MAIN_HAND;
        var target = new BlockPos(13, 211, 11);
        var source = BuiltInRegistries.BLOCK.getOptional(Identifier.parse("ic2:coolant")).orElseThrow();
        var tank = BuiltInRegistries.BLOCK.getOptional(Identifier.parse("ic2:iron_tank")).orElseThrow();
        if (!level.isEmptyBlock(target) || !level.isEmptyBlock(target.south()))
            throw new AssertionError("Cell test area already in use");
        try {
            level.setBlockAndUpdate(target.south(), Blocks.GLASS.defaultBlockState());
            level.setBlockAndUpdate(target, source.defaultBlockState());
            if (!((LiquidBlock) source).pickupBlock(player, level, target, level.getBlockState(target)).isEmpty()
                    || !level.getBlockState(target).is(source)) throw new AssertionError("Manual bucket pickup allowed");
            var stack = new ItemStack(item("fluid_cell"));
            stack.set(DataComponents.CUSTOM_NAME, LABEL);
            player.setItemInHand(hand, stack);
            var world = InteractionEvent.RIGHT_CLICK_ITEM.invoker();
            for (int i=1;i<36;i++) player.getInventory().setItem(i,new ItemStack(net.minecraft.world.item.Items.STONE,64));
            stack.setCount(2);
            if (world.click(player,hand).isTrue() || stack.getCount()!=2 || !level.getBlockState(target).is(source))
                throw new AssertionError("Full inventory world pickup");
            stack.setCount(1);
            var pickup = world.click(player, hand);
            if (!pickup.isTrue() || !level.isEmptyBlock(target)
                    || !player.getItemInHand(hand).is(item("coolant_cell"))) {
                throw new AssertionError("Source pickup " + pickup.value() + " at " + player.getEyePosition()
                        + " looking " + player.getViewVector(1) + " reach=" + player.blockInteractionRange()
                        + " hit=" + player.pick(player.blockInteractionRange(), 1, true).getLocation()
                        + " stack=" + player.getItemInHand(hand) + " target=" + level.getBlockState(target));
            }
            var held=player.getItemInHand(hand);
            held.setCount(2);
            if (world.click(player,hand).isTrue() || held.getCount()!=2 || !level.isEmptyBlock(target))
                throw new AssertionError("Full inventory world placement");
            held.setCount(1);
            var placement = world.click(player, hand);
            if (!placement.isTrue() || !level.getBlockState(target).is(source)
                    || !player.getItemInHand(hand).is(item("fluid_cell"))
                    || !LABEL.equals(player.getItemInHand(hand).get(DataComponents.CUSTOM_NAME)))
                throw new AssertionError("Cell placement " + placement.value() + " at " + player.getEyePosition()
                        + " looking " + player.getViewVector(1) + " reach=" + player.blockInteractionRange()
                        + " hit=" + player.pick(player.blockInteractionRange(), 1, true).getLocation()
                        + " stack=" + player.getItemInHand(hand) + " target=" + level.getBlockState(target)
                        + " name=" + player.getItemInHand(hand).get(DataComponents.CUSTOM_NAME));
            for (int i=1;i<36;i++) player.getInventory().setItem(i,ItemStack.EMPTY);
            level.setBlockAndUpdate(target, tank.defaultBlockState());
            player.setItemInHand(hand, new ItemStack(item("coolant_cell"), 2));
            var port = InteractionEvent.RIGHT_CLICK_BLOCK.invoker();
            if (!port.click(player, hand, target, Direction.NORTH).isTrue()
                    || !player.getItemInHand(hand).is(item("fluid_cell"))) throw new AssertionError("Stacked tank fill");
            for (int i = 0; i < 2; i++) {
                player.setItemInHand(hand, new ItemStack(item("fluid_cell")));
                if (!port.click(player, hand, target, Direction.NORTH).isTrue()
                        || !player.getItemInHand(hand).is(item("coolant_cell"))) throw new AssertionError("Tank drain " + i);
            }
            player.setItemInHand(hand, new ItemStack(item("fluid_cell")));
            if (port.click(player, hand, target, Direction.NORTH).isTrue()
                    || !player.getItemInHand(hand).is(item("fluid_cell"))) throw new AssertionError("Duplicated coolant");
            var vessel=(ic2.api.transport.FluidPort)level.getBlockEntity(target);
            var type=BuiltInRegistries.FLUID.getOptional(Identifier.parse("ic2:coolant")).orElseThrow();
            var cells=ic2.port.fluids.NativeCells.resolve();
            var shell=new ItemStack(cells.empty());
            shell.set(DataComponents.CUSTOM_NAME,LABEL);
            player.setItemInHand(hand,shell.copy());
            if (vessel.fill("ic2:coolant",377,false)!=377 || !port.click(player,hand,target,Direction.NORTH).isTrue()
                    || !vessel.fluidId().isEmpty() || !ItemStack.matches(player.getItemInHand(hand),
                            cells.write(shell,type,DataComponentPatch.EMPTY,377)))
                throw new AssertionError("Partial 377 withdrawal");
            if (port.click(player,hand,target,Direction.NORTH).isTrue() || !vessel.fluidId().isEmpty())
                throw new AssertionError("Reversed same-tick transfer");
            player.setItemInHand(hand,player.getItemInHand(hand).copy());
            if (vessel.fill("ic2:coolant",623,false)!=623 || !port.click(player,hand,target,Direction.NORTH).isTrue()
                    || !vessel.fluidId().isEmpty() || !ItemStack.matches(player.getItemInHand(hand),
                            cells.write(shell,type,DataComponentPatch.EMPTY,1000)))
                throw new AssertionError("Partial 623 top-off");
            player.setItemInHand(hand,player.getItemInHand(hand).copy());
            if (vessel.fill("ic2:coolant",31001,false)!=31001 || !port.click(player,hand,target,Direction.NORTH).isTrue()
                    || vessel.drain("ic2:coolant",40000,true)!=32000 || !ItemStack.matches(player.getItemInHand(hand),
                            cells.write(shell,type,DataComponentPatch.EMPTY,1)))
                throw new AssertionError("1 mB remainder");
            player.setShiftKeyDown(true);
            player.setItemInHand(hand,player.getItemInHand(hand).copy());
            if (vessel.drain("ic2:coolant",1,false)!=1 || !port.click(player,hand,target,Direction.NORTH).isTrue()
                    || vessel.drain("ic2:coolant",40000,true)!=32000 || !ItemStack.matches(player.getItemInHand(hand),shell))
                throw new AssertionError("Partial 1 mB return");
        } finally {
            level.setBlockAndUpdate(target, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(target.south(), Blocks.AIR.defaultBlockState());
        }
    }

    private void verify(ServerLevel level) {
        var sample = BuiltInRegistries.FLUID.getOptional(Identifier.parse("ic2_cell_probe:sample")).orElseThrow();
        var universal = item("universal_cell");
        partial(level,sample,Fluids.WATER,universal,universal,false);
        partial(level,sample,Fluids.WATER,universal,universal,true);
        var empty = item("fluid_cell");
        for (String name : TYPES.split(" ")) {
            String mod = name.equals("water") || name.equals("lava") ? "minecraft" : "ic2";
            var fluid = BuiltInRegistries.FLUID.getOptional(Identifier.fromNamespaceAndPath(mod, name)).orElseThrow();
            var full = item(name.equals("construction_foam") ? "cf_cell" : name + "_cell");
            var wrong = fluid == Fluids.LAVA ? Fluids.WATER : Fluids.LAVA;
            Item partial = item(switch (name) {
                case "water", "weed_ex" -> "partial_" + name + "_cell";
                default -> "universal_cell";
            });
            check(empty, 1, fluid, true, 999, true, 999, partial);
            check(empty, 1, fluid, true, 999, false, 999, empty);
            check(empty, 2, fluid, true, 1, true, 0, empty);
            partial(level,fluid,wrong,full,partial,false);
            partial(level,fluid,wrong,full,item("universal_cell"),true);
            check(empty, 1, fluid, true, 1000, false, 1000, empty);
            check(empty, 1, fluid, true, 2000, true, 1000, full);
            check(full, 1, fluid, true, 1000, true, 0, full);
            check(full, 1, wrong, false, 1000, true, 0, full);
            check(full, 1, fluid, false, 999, true, 999, partial);
            check(full, 1, fluid, false, 999, false, 999, full);
            check(full, 1, fluid, false, 1000, false, 1000, full);
            check(full, 1, fluid, false, 2000, true, 1000, empty);
            // No spare slot for a container of another type.
            check(empty, 2, fluid, true, 1000, true, 0, empty);
        }
    }

    private void check(Item input, int count, Fluid fluid, boolean insert, int limit, boolean commit,
                       int expected, Item expectedItem) {
        var stack = new ItemStack(input, count);
        stack.set(DataComponents.CUSTOM_NAME, LABEL);
        var slot = new SimpleContainer(stack);
        long actual = transfer(slot, fluid, insert, limit, commit);
        var result = slot.getItem(0);
        if (actual != expected || !result.is(expectedItem) || result.getCount() != count
                || !LABEL.equals(result.get(DataComponents.CUSTOM_NAME))) {
            throw new AssertionError(input + " " + fluid + " insert=" + insert + " limit=" + limit
                    + " commit=" + commit + " observed " + actual + " mB and " + result + " expected "
                    + expected + " mB and " + count + " " + expectedItem);
        }
    }

    private static ItemStack roundTrip(ServerLevel level, ItemStack stack) {
        var ops=level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        var nbt=ItemStack.CODEC.encodeStart(ops,stack).getOrThrow();
        var saved=ItemStack.CODEC.parse(ops,nbt).getOrThrow();
        var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),level.registryAccess());
        try {
            ItemStack.STREAM_CODEC.encode(buf,saved);
            var sync=ItemStack.STREAM_CODEC.decode(buf);
            if (!ItemStack.matches(stack,sync) || buf.isReadable())
                throw new AssertionError("Cell codec mismatch "+stack+" -> "+nbt+" -> "+sync);
            return sync;
        } finally { buf.release(); }
    }

    private void partial(ServerLevel level, Fluid fluid, Fluid wrong, Item full, Item partial, boolean marked) {
        var empty = new ItemStack(item("fluid_cell"));
        empty.set(DataComponents.CUSTOM_NAME, LABEL);
        var before=empty.copy();
        var slot=new SimpleContainer(empty);
        var patch=marked?TankProbe.PATCH:DataComponentPatch.EMPTY;
        var mismatch=marked?DataComponentPatch.EMPTY:TankProbe.PATCH;
        if (transfer(slot,fluid,true,377,true,patch)!=377 || !slot.getItem(0).is(partial))
            throw new AssertionError("Initial partial "+fluid+" "+slot.getItem(0));
        var saved = roundTrip(level,slot.getItem(0));
        slot.setItem(0,saved.copy());
        if (transfer(slot,wrong,true,100,true,patch)!=0 || transfer(slot,fluid,true,1,true,mismatch)!=0
                || transfer(slot,fluid,false,1,true,mismatch)!=0 || transfer(slot,fluid,true,1000,false,patch)!=623
                || transfer(slot,fluid,false,1000,false,patch)!=377 || !ItemStack.matches(saved,slot.getItem(0)))
            throw new AssertionError("Mix or rollback "+fluid+" "+slot.getItem(0));
        if (transfer(slot,fluid,true,999,true,patch)!=623 || !slot.getItem(0).is(marked?partial:full))
            throw new AssertionError("Top off "+fluid+" "+slot.getItem(0));
        slot.setItem(0,roundTrip(level,slot.getItem(0)));
        // The sample fluid deliberately has no block representation. World placement must fail closed.
        if (marked || full == item("universal_cell")) {
            var position = new BlockPos(8,223,8);
            if (!level.isEmptyBlock(position)
                    || !ic2.port.fluids.WorldCells.transfer(level,position,slot.getItem(0)).isEmpty()
                    || !level.isEmptyBlock(position)) throw new AssertionError("Spilled tagged or non-placeable fluid");
        }
        if (transfer(slot,fluid,false,623,true,patch)!=623 || !ItemStack.matches(saved,slot.getItem(0)))
            throw new AssertionError("Partial drain "+fluid+" "+slot.getItem(0));
        if (transfer(slot,fluid,false,1000,true,patch)!=377 || !ItemStack.matches(before,slot.getItem(0)))
            throw new AssertionError("Drain remainder "+fluid+" "+slot.getItem(0));
    }

    final long transfer(SimpleContainer slot, Fluid fluid, boolean insert, int amount, boolean commit) {
        return transfer(slot,fluid,insert,amount,commit,DataComponentPatch.EMPTY);
    }
    abstract long transfer(SimpleContainer slot, Fluid fluid, boolean insert, int amount, boolean commit,
                           DataComponentPatch patch);
}
