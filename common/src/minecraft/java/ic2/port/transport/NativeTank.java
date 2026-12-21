package ic2.port.transport;

import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.ObjIntConsumer;
import java.util.function.Supplier;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/** All faces of one tank or pipe participate in a single loader transaction journal. */
public final class NativeTank {
    public interface Owner {
        NativeTank nativeTank();
        default NativeTank secondaryTank() { return null; }
        default boolean nativeTransferPending() {
            return nativeTank() != null && nativeTank().pending()
                    || secondaryTank() != null && secondaryTank().pending();
        }
    }

    /** Access the machine's committed state without imposing a second serialization format. */
    public record Contents(int capacity, Supplier<String> fluid, IntSupplier amount, ObjIntConsumer<String> apply) {
        public Contents {
            if (capacity <= 0) throw new IllegalArgumentException("Tank capacity");
        }
    }

    /** Binding a directional FluidPort this way preserves its recipe and per-tick counters. */
    public static <T extends BlockEntity & Owner> NativeTank inlet(T owner, int capacity, Supplier<String> fluid,
             IntSupplier amount, ic2.api.transport.FluidPort port, Predicate<Direction> open,
             Predicate<String> accepts) {
        return new NativeTank(owner, new Contents(capacity,fluid,amount,(id,after) -> {
            int delta = after - amount.getAsInt();
            if (delta < 0 || port.fill(id,delta,false) != delta)
                throw new IllegalStateException("IC2 fluid inlet changed during a transaction");
        }),open,side -> false,accepts);
    }

    public static <T extends BlockEntity & Owner> NativeTank outlet(T owner, int capacity,
             IntSupplier amount, ic2.api.transport.FluidPort port, Predicate<Direction> open) {
        return new NativeTank(owner, new Contents(capacity,port::fluidId,amount,(id,after) -> {
            int delta = amount.getAsInt() - after;
            if (delta < 0 || port.drain(port.fluidId(),delta,false) != delta)
                throw new IllegalStateException("IC2 fluid outlet changed during a transaction");
        }),side -> false,open,id -> false);
    }

    private final BlockEntity owner;
    private final Predicate<Direction> input, output;
    private final Predicate<String> accepts;
    private final Contents storage;
    private Object handler;
    private String stagedId;
    private int stagedAmount, guaranteed;

    public <T extends BlockEntity & Owner> NativeTank(T owner, Reservoir storage, Predicate<Direction> input,
                                                     Predicate<Direction> output, Predicate<String> accepts) {
        this(owner,new Contents(storage.capacity,storage::fluidId,storage::amount,storage::restore),input,output,accepts);
    }

    public <T extends BlockEntity & Owner> NativeTank(T owner, Contents storage, Predicate<Direction> input,
                                                     Predicate<Direction> output, Predicate<String> accepts) {
        this.owner = owner;
        this.storage = storage;
        this.input = input;
        this.output = output;
        this.accepts = accepts;
    }

    public static Block[] blocks() {
        var transport = Stream.concat(TransportContent.TANKS.keySet().stream(), TransportContent.PIPES.keySet().stream());
        var automation = Stream.of("fluid_regulator","fluid_distributor","weighted_fluid_distributor");
        var thermal = Stream.of(ic2.port.steam.SteamMachine.Type.values()).map(ic2.port.steam.SteamMachine.Type::id);
        var machines = Stream.of("pump","geo_generator","stirling_kinetic_generator");
        var production = Stream.of("ore_washing_plant","blast_furnace","canner","fluid_bottler","cropmatron",
                "matter_generator","replicator","electrolyzer","coke_kiln_grate","liquid_heat_exchanger","reactor_fluid_port",
                "nuclear_reactor","reactor_chamber");
        return Stream.of(transport,automation,thermal,machines,production).flatMap(Function.identity())
                .sorted().map(name -> BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("ic2", name)).orElseThrow())
                .toArray(Block[]::new);
    }

    public static <T> T bind(Level level, BlockPos pos, BlockEntity entity, Direction side,
                             boolean secondary, Class<T> type, Function<NativeTank, T> create) {
        if (!(entity instanceof Owner tile) || entity.getLevel() != level || !entity.getBlockPos().equals(pos)
                || !live(entity)) return null;
        NativeTank tank = secondary ? tile.secondaryTank() : tile.nativeTank();
        if (tank == null || !tank.open(side)) return null;
        if (tank.handler == null) tank.handler = create.apply(tank);
        return type.cast(tank.handler);
    }

    /** Cached wrappers never load chunks or follow a replacement tank at the same coordinates. */
    private boolean live() { return live(owner); }

    private static boolean live(BlockEntity owner) {
        if (!(owner.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || owner.isRemoved()) return false;
        var pos = owner.getBlockPos();
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk != null && chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK) == owner;
    }

    public boolean local(BlockEntity endpoint) { return endpoint == owner; }

    /** Port faces share the core journal, but removal of one port invalidates only its own views. */
    public final class View {
        private final BlockEntity endpoint;
        private final Direction side;

        public View(BlockEntity endpoint, Direction side) {
            this.endpoint = endpoint;
            this.side = side;
        }

        private boolean connected() {
            if (local(endpoint)) return true;
            return live(endpoint) && endpoint instanceof Owner tile
                    && (tile.nativeTank() == NativeTank.this || tile.secondaryTank() == NativeTank.this);
        }

        public boolean canInsert() { return connected() && NativeTank.this.canInsert(side); }
        public boolean canExtract() { return connected() && NativeTank.this.canExtract(side); }
        public boolean accepts(Fluid fluid) { return connected() && NativeTank.this.accepts(side,fluid); }
        public Fluid fluid() { return connected() ? NativeTank.this.fluid(side) : Fluids.EMPTY; }
        public int amount() { return connected() ? NativeTank.this.amount(side) : 0; }
        public int capacity() { return connected() ? NativeTank.this.capacity(side) : 0; }
        public int insert(Fluid fluid,long mb,Runnable checkpoint) {
            return connected() ? NativeTank.this.insert(side,fluid,mb,checkpoint) : 0;
        }
        public int extract(Fluid fluid,long mb,Runnable checkpoint) {
            return connected() ? NativeTank.this.extract(side,fluid,mb,checkpoint) : 0;
        }
    }

    public boolean open(Direction side) {
        return live() && (input.test(side) || output.test(side));
    }

    public boolean canExtract(Direction side) { return live() && output.test(side); }
    public boolean canInsert(Direction side) { return live() && input.test(side); }

    public boolean accepts(Direction side, Fluid fluid) {
        String id = id(fluid);
        return !id.isEmpty() && canInsert(side) && accepts.test(id);
    }

    public static long unitsPerMilliBucket(long bucket) {
        if (bucket <= 0 || bucket % 1000 != 0) throw new IllegalArgumentException("Non-integral fluid unit");
        return bucket / 1000;
    }

    static Fluid resolve(String id) {
        var key = Identifier.tryParse(id);
        if (key == null || !key.toString().equals(id)) return Fluids.EMPTY;
        return BuiltInRegistries.FLUID.getOptional(key).orElse(Fluids.EMPTY);
    }

    static String id(Fluid fluid) {
        if (fluid == Fluids.EMPTY) return "";
        var key = BuiltInRegistries.FLUID.getKey(fluid);
        return key != null && BuiltInRegistries.FLUID.getValue(key) == fluid ? key.toString() : "";
    }

    private String currentId() { return pending() ? stagedId : savedFluidId(); }
    private int currentAmount() { return pending() ? stagedAmount : savedAmount(); }

    public Fluid fluid(Direction side) {
        return !open(side) || currentAmount() == 0 ? Fluids.EMPTY : resolve(currentId());
    }
    public int amount(Direction side) { return fluid(side) == Fluids.EMPTY ? 0 : currentAmount(); }
    public int capacity(Direction side) { return open(side) ? storage.capacity : 0; }
    public boolean pending() { return stagedId != null; }
    public boolean directAccess() { return !pending() && live(); }

    // The world and vanilla save path only see committed contents. Every loader API face
    // observes the staged state immediately, including a full swap across nested transactions.
    public String savedFluidId() { return savedAmount() == 0 ? "" : storage.fluid.get(); }
    public int savedAmount() { return storage.amount.getAsInt(); }
    // A block broken in a foreign callback cannot drop a pending deposit or withdrawn contents.
    int droppable() { return pending() ? guaranteed : savedAmount(); }

    private void start(Runnable checkpoint) {
        checkpoint.run();
        if (!pending()) {
            stagedId = savedFluidId();
            stagedAmount = guaranteed = savedAmount();
        }
    }

    public int insert(Direction side, Fluid resource, long maxMb, Runnable checkpoint) {
        if (maxMb <= 0 || !canInsert(side)) return 0;
        String id = id(resource);
        int amount = currentAmount();
        if (id.isEmpty() || !accepts.test(id) || amount > 0 && !id.equals(currentId())) return 0;
        int moved = (int) Math.min(maxMb,storage.capacity-amount);
        if (moved <= 0) return 0;
        start(checkpoint);
        stagedId = id;
        stagedAmount += moved;
        return moved;
    }

    public int extract(Direction side, Fluid requested, long maxMb, Runnable checkpoint) {
        if (maxMb <= 0 || requested == Fluids.EMPTY || !canExtract(side) || fluid(side) != requested) return 0;
        start(checkpoint);
        int moved = (int) Math.min(maxMb,stagedAmount);
        stagedAmount -= moved;
        if (stagedAmount == 0) stagedId = "";
        guaranteed = Math.min(guaranteed, stagedAmount);
        return moved;
    }

    public static final class Snapshot {
        private final NativeTank owner;
        private final String fluid;
        private final int amount, guaranteed;

        private Snapshot(NativeTank tank) {
            owner = tank;
            fluid = tank.stagedId;
            amount = tank.stagedAmount;
            guaranteed = tank.guaranteed;
        }
    }

    public Snapshot snapshot() { return new Snapshot(this); }

    public void rollback(Snapshot previous) {
        if (previous.owner != this) throw new IllegalArgumentException("Snapshot belongs to another tank");
        stagedId = previous.fluid;
        stagedAmount = previous.amount;
        guaranteed = previous.guaranteed;
    }

    public void committed() {
        if (!pending()) return;
        storage.apply.accept(stagedId,stagedAmount);
        stagedId = null;
        if (live()) owner.setChanged();
    }
}
