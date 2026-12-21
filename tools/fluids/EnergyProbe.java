package ic2test.cells;

import dev.architectury.event.events.common.CommandRegistrationEvent;
import ic2.api.energy.EnergyNet;
import ic2.api.energy.EnergyNode;
import ic2.api.energy.EnergyPort;
import ic2.api.energy.EnergySides;
import ic2.api.energy.IEnergyNet;
import ic2.api.energy.IEnergyNetEventReceiver;
import ic2.api.energy.NodeStats;
import ic2.api.energy.Side;
import ic2.api.energy.tile.IExplosionPowerOverride;
import ic2.api.energy.tile.IColoredEnergyTile;
import ic2.api.event.ExplosionEvent;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;

/** External add-on using only public APIs. Each phase is separated by a real frozen-world step. */
final class EnergyProbe implements IEnergyNetEventReceiver {
    private static final BlockPos OUTPUT = new BlockPos(2, 303, 3);
    private static final BlockPos ALIAS = OUTPUT.south(2);
    private static final BlockPos INPUT = OUTPUT.east(3);
    private static final BlockPos HIGH = new BlockPos(9, 303, 11);
    private static final BlockPos FUSE = HIGH.east();
    private static final BlockPos SECOND = FUSE.east(2);
    private static final Set<BlockPos> SITE = Set.of(OUTPUT, ALIAS, ALIAS.east(), INPUT, OUTPUT.east(), INPUT.west(), HIGH, FUSE, SECOND);
    private static final AABB AREA = new AABB(9, 301, 9, 15, 306, 14);
    private static EnergyProbe current;
    private static Range range;
    private final IEnergyNet net = EnergyNet.instance;
    private final ServerLevel level;
    private final Source source = new Source(1, 128);
    private final Source high = new Source(2, 384);
    private final Sink sink = new Sink();
    private static final EnergySides CLOSED = new EnergySides() {
        @Override public boolean emitsTo(Side side) { return side == Side.NORTH; }
    };
    private final Fuse fuse = new Fuse();
    private final Set<BlockPos> opened = new HashSet<>();
    private int adds, removes, blasts;
    private int phase;

    private static class Source implements EnergyNode {
        final int tier;
        int energy;
        Source(int tier, int energy) { this.tier = tier; this.energy = energy; }
        @Override public int sourceTier() { return tier; }
        @Override public int availableEu() { return energy; }
        @Override public boolean emitsTo(Side side) { return side == Side.EAST; }
        @Override public void extractEu(int amount) {
            check(amount > 0 && amount <= energy, "source underflow");
            energy -= amount;
        }
    }

    private static class Sink implements EnergyNode, IColoredEnergyTile {
        int energy, limit = 13, offered, calls;
        DyeColor color = DyeColor.RED;
        @Override public DyeColor getColor(Direction side) { return side == Direction.WEST ? color : null; }
        @Override public int sinkTier() { return 1; }
        @Override public int demandedEu() { return 2000 - energy; }
        @Override public boolean acceptsFrom(Side side) { return side == Side.WEST; }
        @Override public int injectEnergy(Side side, int amount, int tier, boolean simulate) {
            check(side == Side.EAST && tier == 1 && color == DyeColor.RED, "direction or injection tier");
            if (!simulate) {
                offered = amount;
                calls++;
                energy += Math.min(limit, amount);
            }
            return Math.max(0, amount - limit);
        }
    }

    private static class Fuse implements EnergyNode, IExplosionPowerOverride {
        int energy, overloads, vetoes, powers, mode;
        @Override public int sinkTier() { return 1; }
        @Override public int demandedEu() { return 1000 - energy; }
        @Override public void insertEu(int amount) { energy += amount; }
        @Override public boolean onOverload(int tier) {
            check(tier == 2, "wrong overload tier");
            overloads++;
            return mode == 0;
        }
        @Override public boolean shouldExplode() {
            vetoes++;
            return mode == 2;
        }
        @Override public float getExplosionPower(int tier, float fallback) {
            check(tier == 2 && fallback == 2.5f, "wrong blast defaults");
            powers++;
            return 0.4f;
        }
    }

    private EnergyProbe(ServerLevel level) { this.level = level; }

    private static void check(boolean test, String message) {
        if (!test) throw new AssertionError("EU network: " + message);
    }

    static void register() {
        ExplosionEvent.START.register(event -> {
            if (current != null && event.getWorld() == current.level
                    && (event.pos.equals(Vec3.atCenterOf(FUSE)) || event.pos.equals(Vec3.atCenterOf(SECOND)))) {
                check(event.power == 0.4f && event.radiationRange == 0, "incorrect electrical power");
                current.blasts++;
            }
        });
        CommandRegistrationEvent.EVENT.register((dispatcher, build, selection) -> {
            for (int index = 0; index <= 8; index++) {
                int phase = index;
                dispatcher.register(Commands.literal("ic2_eu_range_" + phase).executes(context -> {
                    try {
                        if (phase == 0) range = new Range(context.getSource().getLevel());
                        range.run(phase);
                        if (phase == 8) range = null;
                    } catch (RuntimeException | AssertionError e) {
                        e.printStackTrace();
                        context.getSource().sendFailure(Component.literal("IC2_RANGE_FAIL " + e));
                        return 0;
                    }
                    context.getSource().sendSuccess(() -> Component.literal("IC2_RANGE_PASS_" + phase), false);
                    return 1;
                }));
            }
            for (int index = 0; index <= 4; index++) {
                int phase = index;
                dispatcher.register(Commands.literal("ic2_check_eu_" + phase).executes(context -> {
                    try {
                        var level = context.getSource().getLevel();
                        if (phase == 0) {
                            check(current == null, "previous probe still running");
                            current = new EnergyProbe(level);
                        }
                        check(current != null && current.level == level && current.phase++ == phase, "probe phase " + phase);
                        current.verify(phase);
                        if (phase == 4) current = null;
                    } catch (RuntimeException | AssertionError e) {
                        e.printStackTrace();
                        context.getSource().sendFailure(Component.literal("IC2_EU_FAIL " + e));
                        return 0;
                    }
                    context.getSource().sendSuccess(() -> Component.literal("IC2_EU_PASS_" + phase), false);
                    return 1;
                }));
            }
        });
    }

    @Override public void onAdd(EnergyPort port) {
        if (port.level() != level || !SITE.contains(port.pos())) return;
        check(opened.add(port.pos()), "duplicate connection " + port.pos());
        adds++;
    }
    @Override public void onRemove(EnergyPort port) {
        if (port.level() != level || !SITE.contains(port.pos())) return;
        check(opened.remove(port.pos()), "missing connection " + port.pos());
        removes++;
    }

    private BlockEntity barrel(BlockPos pos, EnergyNode node) {
        check(level.setBlockAndUpdate(pos, Blocks.BARREL.defaultBlockState()), "place barrel " + pos);
        var block = level.getBlockEntity(pos);
        var restrictions = pos.equals(ALIAS) ? CLOSED : null;
        check(block != null && net.addTile(block, node, restrictions) && net.addTile(block, node, restrictions),
                "register " + pos);
        return block;
    }

    private void stats(BlockPos pos, int input, int output) {
        var sample = net.getNodeStats(level, pos);
        check(sample != null && sample.getEnergyIn() == input && sample.getEnergyOut() == output
                && sample.getVoltage() == 1, "unexpected statistics " + pos + ": " + sample);
        check(sample.equals(net.getNodeStats(level.getBlockEntity(pos))), "tile lookup " + pos);
    }

    private void verify(int step) {
        switch (step) {
            case 0 -> {
                for (var pos : SITE) check(level.isEmptyBlock(pos), "occupied site " + pos);
                check(level.getEntitiesOfClass(ItemEntity.class, AREA).isEmpty(), "item near fuses");
                check(net.getPowerFromTier(2) == 128 && net.getTierFromPower(1) == -1, "tier table");
                net.registerEventReceiver(this);
                var producer = barrel(OUTPUT, source);
                check(!net.addTile(producer, high), "conflicting enrollment");
                barrel(ALIAS, source);
                barrel(ALIAS.east(), sink);
                barrel(INPUT, sink);
                barrel(HIGH, high);
                barrel(FUSE, fuse);
                barrel(SECOND, fuse);
                var iron = BuiltInRegistries.BLOCK.getOptional(Identifier.parse("ic2:insulated_iron_cable")).orElseThrow();
                level.setBlockAndUpdate(OUTPUT.east(), iron.defaultBlockState());
                @SuppressWarnings("unchecked")
                var color = (EnumProperty<DyeColor>) iron.getStateDefinition().getProperty("color");
                level.setBlockAndUpdate(INPUT.west(), iron.defaultBlockState().setValue(color, DyeColor.RED));
                check(net.getTile(level, OUTPUT) == null, "power transferred before tick");
            }
            case 1 -> {
                check(opened.equals(SITE) && adds == 9 && removes == 0, "first events: " + opened);
                check(source.energy == 114 && sink.calls == 1 && sink.energy == 13 && sink.offered == 31,
                        "partial acceptance: " + source.energy + ", " + sink.energy + " of " + sink.offered);
                check(net.getTile(level, OUTPUT) == source && net.getTile(level, ALIAS) == source
                        && net.getSubTile(level, ALIAS).owner() == level.getBlockEntity(ALIAS), "port identity");
                stats(OUTPUT, 0, 13);
                stats(ALIAS, 0, 13);
                stats(INPUT, 13, 0);
                stats(OUTPUT.east(), 13, 13);
                check(high.energy == 256 && fuse.energy == 128 && fuse.overloads == 2
                        && fuse.vetoes == 0 && blasts == 0, "per-port overload handlers");
                check(level.getBlockState(INPUT.west()).getValue(PipeBlock.EAST), "matching cable missing arm");
                sink.color = DyeColor.BLUE;
                fuse.mode = 1;
            }
            case 2 -> {
                check(source.energy == 114 && sink.calls == 1 && sink.energy == 13, "closed face transfer");
                check(NodeStats.IDLE.equals(net.getNodeStats(level, OUTPUT)), "idle packet statistics");
                check(high.energy == 128 && fuse.energy == 256 && fuse.overloads == 4 && fuse.vetoes == 2
                        && fuse.powers == 0 && blasts == 0 && !level.isEmptyBlock(FUSE), "explosion veto");
                check(!level.getBlockState(INPUT.west()).getValue(PipeBlock.EAST), "mismatched cable arm");
                sink.color = DyeColor.RED;
                sink.limit = 0;
                fuse.mode = 2;
            }
            case 3 -> {
                check(source.energy == 114 && sink.calls == 2 && sink.energy == 13, "full rejection debit");
                check(high.energy == 0 && fuse.energy == 384 && fuse.overloads == 6 && fuse.vetoes == 4
                        && fuse.powers == 2 && blasts == 2 && level.isEmptyBlock(FUSE) && level.isEmptyBlock(SECOND),
                        "electrical blasts " + blasts + ", callbacks " + fuse.overloads);
                var sourceBlock = level.getBlockEntity(OUTPUT);
                check(net.removeTile(sourceBlock) && !net.removeTile(sourceBlock), "unregistration");
                var old = level.getBlockEntity(ALIAS);
                level.removeBlock(ALIAS, false);
                barrel(ALIAS, source);
                check(!net.removeTile(old) && !net.addTile(old, source), "stale tile registration");
                sink.limit = 13;
            }
            case 4 -> {
                check(net.getTile(level, OUTPUT) == null && net.getTile(level, ALIAS) == source,
                        "stale port or missing new owner");
                check(source.energy == 114 && sink.energy == 13, "forwarding through removed endpoint");
                check(adds == 10 && removes == 4 && opened.size() == 6, "events " + adds + "/" + removes);
                net.unregisterEventReceiver(this);
                for (var pos : SITE) {
                    var tile = level.getBlockEntity(pos);
                    if (tile != null) net.removeTile(tile);
                    level.removeBlock(pos, false);
                }
                level.getEntitiesOfClass(ItemEntity.class, AREA).forEach(ItemEntity::discard);
            }
        }
    }

    /** Retained, non-ticking chunks must not act like permanently unloaded tiles. */
    private static final class Range {
        private static final int BASE = 64;
        private static final int ENERGY = 500_000;
        private final IEnergyNet net = EnergyNet.instance;
        private final ServerLevel level;
        private final Source source = new Source(1, ENERGY);
        private final EnergyNode sink = new EnergyNode() {
            @Override public int sinkTier() { return 1; }
            @Override public int demandedEu() { return ENERGY - received; }
            @Override public void insertEu(int amount) { received += amount; }
        };
        private BlockPos input, output;
        private BlockEntity inTile, outTile;
        private int edge, received, before, saved;

        Range(ServerLevel level) { this.level = level; }

        private boolean loaded(int cx) { return level.getChunkSource().getChunkNow(cx, BASE) != null; }
        private BlockPos start(int cx) { return new BlockPos(cx << 4, 303, (BASE << 4) + 8); }
        private BlockPos wire() { return input.south(3); }
        private void machine(int offset, String name) {
            var pos = wire().east(offset);
            check(level.isEmptyBlock(pos), "native line occupied");
            var state = BuiltInRegistries.BLOCK.getOptional(Identifier.parse("ic2:" + name)).orElseThrow()
                    .defaultBlockState();
            if (offset != 0) state = state.setValue(FACING, Direction.EAST);
            level.setBlockAndUpdate(pos, state);
            if (offset < 0) {
                var owner = level.getBlockEntity(pos);
                var data = owner.saveCustomOnly(level.registryAccess());
                data.putInt("ic2Energy", 32000);
                owner.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), data));
                owner.setChanged();
            }
        }
        private int balance() {
            int supply = level.getBlockEntity(wire().west()).saveCustomOnly(level.registryAccess()).getIntOr("ic2Energy", -1);
            int stored = level.getBlockEntity(wire().east()).saveCustomOnly(level.registryAccess()).getIntOr("ic2Energy", -1);
            check(supply + stored == 32000 && supply >= 0 && stored >= 0, "native balance " + supply + "/" + stored);
            return stored;
        }
        private void bind() {
            inTile = level.getBlockEntity(input);
            outTile = level.getBlockEntity(output);
            check(inTile != null && outTile != null && net.addTile(outTile, source) && net.addTile(inTile, sink),
                    "binding across chunk boundary");
        }
        private void sleeping() {
            check(loaded(edge) && !level.shouldTickBlocksAt(input) && level.shouldTickBlocksAt(output),
                    "expected non-ticking edge " + edge + ", loaded " + loaded(edge));
            check(level.getBlockEntity(input) == inTile, "non-ticking chunk replaced block entity");
            check(net.getTile(level, output) == source && net.getTile(level, input) == null, "inactive port visible");
            check(NodeStats.IDLE.equals(net.getNodeStats(outTile)), "idle source traffic");
            check(net.getTile(level, wire()) == null && net.getTile(level, wire().east()) == null,
                    "non-ticking conductor or storage is live");
        }
        private void live() {
            check(loaded(edge) && level.shouldTickBlocksAt(input), "not ticking at edge");
            check(level.getBlockEntity(input) == inTile && net.getTile(level, input) == sink, "no reactivation");
            check(received > before && source.energy + received == ENERGY, "lost or duplicate packet");
            check(new NodeStats(32, 0, 1).equals(net.getNodeStats(inTile)), "double registration");
            check(balance() > saved && new NodeStats(32, 32, 1).equals(net.getNodeStats(level, wire())),
                    "native wire did not reconnect");
        }

        void run(int phase) {
            switch (phase) {
                case 0 -> {
                    edge = BASE;
                    while (edge < BASE + 8 && loaded(edge) && level.shouldTickBlocksAt(start(edge))) edge++;
                    check(edge > BASE && loaded(edge), "no loaded edge found at " + edge);
                    input = start(edge);
                    output = input.west();
                    check(level.isEmptyBlock(input) && level.isEmptyBlock(output), "occupied remote site");
                    level.setBlockAndUpdate(input, Blocks.BARREL.defaultBlockState());
                    level.setBlockAndUpdate(output, Blocks.BARREL.defaultBlockState());
                    machine(-1, "batbox");
                    machine(0, "insulated_copper_cable");
                    machine(1, "cesu");
                    bind();
                }
                case 1 -> {
                    sleeping();
                    check(source.energy == ENERGY && received == 0 && balance() == 0, "pre-connection debit");
                    level.setChunkForced(edge, BASE, true);
                }
                case 2 -> {
                    live();
                    level.setChunkForced(edge, BASE, false);
                }
                case 3 -> {
                    sleeping();
                    before = received;
                    saved = balance();
                }
                case 4 -> {
                    sleeping();
                    check(before == received && balance() == saved, "crossed paused chunk");
                    level.setChunkForced(edge, BASE, true);
                }
                case 5 -> {
                    live();
                    saved = balance();
                    level.setChunkForced(edge, BASE, false);
                    level.setChunkForced(BASE, BASE, false);
                }
                case 6 -> {
                    check(!loaded(edge) && !loaded(edge - 1), "remote chunks still loaded");
                    check(net.getTile(level, input) == null && net.getTile(level, output) == null, "old port visible");
                    check(!loaded(edge) && !loaded(edge - 1), "lookup loaded chunk");
                    before = received;
                    level.setChunkForced(BASE, BASE, true);
                    level.setChunkForced(edge, BASE, true);
                }
                case 7 -> {
                    check(loaded(edge) && level.shouldTickBlocksAt(input), "unavailable fresh chunks");
                    check(inTile != level.getBlockEntity(input) && outTile != level.getBlockEntity(output),
                            "old tiles still active");
                    check(received == before && net.getTile(level, input) == null && net.getTile(level, output) == null,
                            "new owner inherited registration");
                    check(balance() > saved, "native restart did not restore the line");
                    var old = inTile;
                    bind();
                    check(!net.removeTile(old), "removed another owner's registration");
                }
                case 8 -> {
                    live();
                    check(net.removeTile(inTile) && net.removeTile(outTile), "release");
                    level.removeBlock(input, false);
                    level.removeBlock(output, false);
                    for (int x = -1; x <= 1; x++) level.removeBlock(wire().east(x), false);
                    level.setChunkForced(edge, BASE, false);
                    level.setChunkForced(BASE, BASE, false);
                }
            }
        }
    }
}
